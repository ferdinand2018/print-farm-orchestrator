package io.printfarm.clients;

import io.printfarm.api.printer.PrinterApi;
import io.printfarm.config.PartnerConfig;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(name = "${client.printer.name:octoprint}", url = "${client.printer.host}",
        configuration = PartnerConfig.PrinterSettings.class)
public interface PrinterFeignClient extends PrinterApi {
}
