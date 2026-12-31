#!/usr/bin/env python3
"""Run only against the disposable local profile. No access to real printers is needed."""
from datetime import datetime, timezone
from json import dumps, loads
from urllib.request import Request, build_opener, ProxyHandler
from urllib.error import HTTPError
from uuid import uuid4

client = build_opener(ProxyHandler({}))
base = 'http://127.0.0.1:8080/api/v1/'


def call(path, body=None, method='POST'):
    request = Request(base + path, data=dumps(body).encode() if body is not None else None,
                      headers={'Content-Type': 'application/json'}, method=method)
    try:
        with client.open(request, timeout=20) as reply:
            data = reply.read()
            return loads(data) if data else None
    except HTTPError as error:
        raise SystemExit(f'{path} returned HTTP {error.code}: {error.read().decode()}') from error


def run():
    order = dict(source='shop', externalId='A-48', model='bracket-v1', material='PLA', color='black',
                 quantity=48, dueAt='2031-07-01T13:00:00Z', urgent=False)
    order_id = call('orders', order)['id']
    assert call('orders', order)['id'] == order_id
    preview = call('plans/preview')
    print('Order', order_id, '• new batches', len(preview['slots']))
    for slot in preview['slots']:
        print(slot['printerId'], slot['startAt'], '→', slot['endAt'], slot['pieces'], 'pieces')
    if not any(slot['orderId'] == order_id for slot in preview['slots']):
        print('No new batches for this order.', preview['warnings'])
        return
    confirmation = {key: preview[key] for key in ('revision', 'anchor', 'algorithm')}
    jobs = call('plans/confirm', confirmation)
    job = next(item for item in jobs if item['orderId'] == order_id)
    path = f"attempts/{job['id']}/"
    assert call(path + 'reserve')['state'] == 'READY'
    assert call(path + 'start', dict(materialChecked=True, bedClear=True))['state'] == 'PRINTING'
    call('telemetry/simulate', dict(version=1, source='demo', eventId=str(uuid4()), sequence=1,
                                    printerId=job['printerId'], attemptId=job['id'], kind='COMPLETED',
                                    recordedAt=datetime.now(timezone.utc).isoformat(timespec='milliseconds')))
    quality = dict(accepted=job['pieces'] - 2, usedGrams=job['grams'], bedClear=True)
    for _ in range(2):
        assert call(path + 'inspect', quality)['state'] == 'DONE'
    report = call(f'orders/{order_id}', method='GET')
    print('Accepted', report['accepted'], '• remaining', report['remaining'], '• state', report['state'])
    print('Profiles after inspection', [s['profileId'] for s in call('plans/preview')['slots']
                                            if s['orderId'] == order_id])


if __name__ == '__main__':
    run()
