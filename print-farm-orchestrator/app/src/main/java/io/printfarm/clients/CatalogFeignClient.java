package io.printfarm.clients;

import io.printfarm.api.catalog.CatalogApi;
import io.printfarm.config.PartnerConfig;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(name = "${client.catalog.name:material-catalog}", url = "${client.catalog.host}",
        configuration = PartnerConfig.CatalogSettings.class)
public interface CatalogFeignClient extends CatalogApi {
}
