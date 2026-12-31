package io.printfarm;

import io.printfarm.support.ComponentTest;
import io.printfarm.utils.FarmDatabase;
import io.printfarm.utils.FarmHttp;
import io.printfarm.utils.KafkaProbe;
import io.printfarm.utils.WiremockUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

public abstract class FarmComponentTest extends ComponentTest {

    protected FarmHttp api;
    protected FarmDatabase db;
    protected KafkaProbe kafka;
    protected WiremockUtils wiremock;

    @BeforeEach
    final void connectToFarm() throws Exception {
        db = new FarmDatabase(postgres());
        api = new FarmHttp(baseUri());
        kafka = new KafkaProbe(bootstrapServers());
        wiremock = new WiremockUtils(partners(), printerKey());
    }

    protected final long historySize() {
        return cassandra().execute("SELECT count(*) FROM " + keyspace() + ".printer_history").one().getLong(0);
    }

    @AfterEach
    final void closeFarmClients() throws Exception {
        try (var connection = db; var client = api) {
            if (wiremock != null) {
                wiremock.verifyNoTraceData();
            }
        }
    }
}
