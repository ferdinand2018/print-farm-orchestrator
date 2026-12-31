package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.generator.FarmDataGenerator.ORDER;
import static io.printfarm.utils.TestMatcher.status;
import static org.assertj.core.api.Assertions.assertThat;

class GetPrometheusMetricsTest extends FarmComponentTest {

    @Test
    void exposesBusinessCountersWithoutTraceExemplars() {
        //given
        var initial = api.openMetrics();
        status(initial, 200);
        double before = orderCount(initial.body());

        //when
        status(api.post("orders", ORDER), 202);
        var response = api.openMetrics();

        //then
        status(response, 200);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/openmetrics-text");
        assertThat(response.body()).contains("farm_orders_total{", "# EOF")
                .doesNotContain("trace_id=", "span_id=", "traceId=", "spanId=");
        assertThat(orderCount(response.body())).isEqualTo(before + 1);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order")).isOne();
    }

    private double orderCount(String metrics) {
        return metrics.lines()
                .filter(line -> line.startsWith("farm_orders_total{"))
                .mapToDouble(line -> Double.parseDouble(line.substring(line.indexOf('}') + 1).trim().split(" ")[0]))
                .sum();
    }
}
