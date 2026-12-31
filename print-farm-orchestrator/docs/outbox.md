# Event delivery and partner recovery

[OutboxService](../app/src/main/java/io/printfarm/service/OutboxService.java) writes both kinds of work to [outbox_event](../app/src/main/resources/db/migration/V3__unified_outbox.sql). The destination selects the delivery path and the event type describes the operation. A successful print attempt can produce several Kafka events without any failed partner requests.

| Destination | Write boundary | Delivery |
| --- | --- | --- |
| Kafka | A domain event belongs to the same PostgreSQL transaction as the order change. A rollback discards both. | [OrderEventProducer](../app/src/main/java/io/printfarm/message/OrderEventProducer.java) sends events in order for each aggregate. The partition key is the order ID. Consumers deduplicate by eventId. |
| Printer, catalog, warehouse | [PartnerCalls](../app/src/main/java/io/printfarm/clients/PartnerCalls.java) passes one failed request to [FailedRequestOutboxService](../app/src/main/java/io/printfarm/service/FailedRequestOutboxService.java) after retry exhaustion, an open circuit or a full bulkhead. REQUIRES_NEW commits it independently of the caller. | [PartnerOutboxWorkerService](../app/src/main/java/io/printfarm/service/PartnerOutboxWorkerService.java) automatically replays allowlisted reads. Warehouse changes and uncertain physical starts require review. |

Each partner row stores request parameters or a JSON or XML payload, an idempotency key, the initial attempt count, the HTTP status when available, an error identifier and timestamps. The application reconstructs the destination from configuration. The saved body does not include credentials, authorization headers or partner replies. [V4](../app/src/main/resources/db/migration/V4__remove_outbox_trace_id.sql) removes the legacy tracing column. Plan retention, access control and archival for the deployment.

## What happens when the material catalog fails

1. The catalog returns three HTTP 503 responses. The configured maximum of three attempts includes the initial call. One exhausted logical call opens that replica's circuit for the catalog. Requests already in flight can finish.
2. A PENDING row records three attempts. A new lookup while the circuit is open receives a separate row with zero attempts. Both callers receive HTTP 503.
3. After the initial delay, the [repository](../app/src/main/java/io/printfarm/repository/OutboxEventRepository.java) claims a row using FOR UPDATE SKIP LOCKED and a 30-second lease. [OutboxDeliveryService](../app/src/main/java/io/printfarm/service/OutboxDeliveryService.java) commits the lease before network I/O. Only the token owner can acknowledge delivery.
4. Success moves the row to SENT. A failed replay updates the existing row and increases replay_count. Delays start at 10, 20 and 40 seconds and are capped at 15 minutes. A permanent failure or six failed replays by default move the row to DEAD.
5. A successful replay confirms the partner can serve the read. The operator must request a fresh start so that current equipment and material checks run again.

HTTP 429 and server failures are eligible for retries. The [error catalog](../app/src/main/java/io/printfarm/model/enums/ErrorCode.java) classifies other 4xx responses as permanent. A physical start with an uncertain outcome goes to REVIEW. Enable start retries only for a gateway that deduplicates by attempt ID.

## Investigation

```sql
SELECT destination, event_type, delivery_state, count(*) AS events,
       min(created_at) AS oldest
FROM outbox_event
WHERE delivery_state <> 'SENT'
GROUP BY destination, event_type, delivery_state
ORDER BY oldest;

SELECT id, idempotency_key, http_status, attempt_count, replay_count,
       last_error, created_at, next_attempt_at
FROM outbox_event
WHERE delivery_state IN ('REVIEW', 'DEAD')
ORDER BY created_at DESC
LIMIT 50;
```

For REVIEW, look up the remote state by idempotency_key. Use [reconciliation](operations.md) for a printer. Verify the warehouse state before repeating an operation with the same attempt ID. The worker never launches a print from a review row. Track the operator decision separately. This project leaves manual review records open.

A crash after remote acknowledgement and before a database update can cause duplicate delivery. Kafka events become eligible again when the lease expires. For partner calls a crash between a failed request and its insert can lose the failure record. Inspect attempts in RESERVING, STARTING or SETTLING. Compare the maximum call duration with the lease when changing timeouts.

Run `./gradlew :component-tests:test --tests '*StartAttemptTest' --tests '*ReserveAttemptTest'` to reproduce failure and recovery cases. The counter `farm_outbox_operations_total` records transitions. Use the first query for the current queue size.
