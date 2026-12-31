package io.printfarm.config;

import feign.Request;
import feign.RequestInterceptor;
import feign.Retryer;
import feign.auth.BasicAuthRequestInterceptor;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import io.printfarm.clients.CatalogFeignClient;
import io.printfarm.clients.PartnerCalls;
import io.printfarm.clients.PrinterFeignClient;
import io.printfarm.clients.RemoteEquipment;
import io.printfarm.clients.Warehouse;
import io.printfarm.clients.WarehouseSoapClient;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.soap.warehouse.ReservationRequest;
import io.printfarm.model.soap.warehouse.ReservationResponse;
import io.printfarm.service.FailedRequestOutboxService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.ws.WebServiceMessage;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.transport.WebServiceConnection;
import org.springframework.ws.transport.http.HttpUrlConnection;
import org.springframework.ws.transport.http.HttpUrlConnectionMessageSender;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

import static io.printfarm.constants.FarmConstants.EXECUTOR_PARTNERS;
import static io.printfarm.constants.PartnerConstants.API_KEY_HEADER;
import static io.printfarm.constants.PartnerConstants.PRINTER_PATH;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "app.partners", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(PartnerProperties.class)
@EnableFeignClients(clients = {PrinterFeignClient.class, CatalogFeignClient.class},
        defaultConfiguration = PartnerConfig.FeignSettings.class)
public class PartnerConfig {

    // Only imported into the corresponding Feign child contexts.
    public static class FeignSettings {

        @Bean
        Retryer noFeignRetry() {
            return Retryer.NEVER_RETRY;
        }
    }

    public static class PrinterSettings {

        @Bean
        Request.Options printerOptions(PartnerProperties properties) {
            return options(properties.getPrinter());
        }

        @Bean
        RequestInterceptor printerHeaders(PartnerProperties properties) {
            var config = properties.getPrinter();
            return request -> {
                if (StringUtils.hasText(config.getSinglePrinterId())) {
                    String prefix = PRINTER_PATH + config.getSinglePrinterId();
                    if (!request.path().startsWith(prefix + "/")) {
                        throw new ValidationException("Unknown printer in single-printer mode");
                    }
                    request.uri(request.path().substring(prefix.length()), false);
                }
                request.header(API_KEY_HEADER, config.getApiKey());
            };
        }
    }

    public static class CatalogSettings {

        @Bean
        Request.Options catalogOptions(PartnerProperties properties) {
            return options(properties.getCatalog());
        }

        @Bean
        RequestInterceptor catalogHeaders(PartnerProperties properties) {
            var config = properties.getCatalog();
            return config.hasCredentials()
                    ? new BasicAuthRequestInterceptor(config.getLogin(), config.getPassword(), StandardCharsets.UTF_8)
                    : request -> { };
        }
    }

    private static Request.Options options(PartnerProperties.Endpoint endpoint) {
        return new Request.Options(endpoint.getConnectTimeout(), endpoint.getReadTimeout(), false);
    }

    @Bean
    PartnerCalls partnerCalls(MeterRegistry meters,
                              PartnerProperties properties,
                              FarmMetrics metrics,
                              FailedRequestOutboxService outbox) {
        return new PartnerCalls(meters, properties, metrics, outbox);
    }

    @Bean
    RemoteEquipment remoteEquipment(PrinterFeignClient printer,
                                    CatalogFeignClient catalog,
                                    PartnerProperties properties,
                                    PartnerCalls calls,

                                    @Qualifier(EXECUTOR_PARTNERS) Executor executor) {
        return new RemoteEquipment(printer, catalog, properties, calls, executor);
    }

    @Bean
    Jaxb2Marshaller warehouseMarshaller() {
        var marshaller = new Jaxb2Marshaller();
        marshaller.setClassesToBeBound(ReservationRequest.class, ReservationResponse.class);
        marshaller.setSchema(new ClassPathResource("wsdl/warehouse.xsd"));
        return marshaller;
    }

    @Bean
    WebServiceTemplate warehouseTemplate(PartnerProperties properties,
                                         Jaxb2Marshaller warehouseMarshaller,
                                         ObjectProvider<SslBundles> bundles) {
        var config = properties.getWarehouse();
        var template = warehouseTransport(warehouseMarshaller);
        template.setDefaultUri(config.getHost());
        template.setMessageSender(warehouseSender(config, warehouseTls(config, bundles)));
        return template;
    }

    private SSLContext warehouseTls(PartnerProperties.Warehouse config, ObjectProvider<SslBundles> bundles) {
        if (!config.isMtlsEnabled()) {
            return null;
        }
        if (!"https".equalsIgnoreCase(URI.create(config.getHost()).getScheme())) {
            throw new IllegalArgumentException("Warehouse mTLS requires HTTPS");
        }
        return bundles.getObject().getBundle("warehouse").createSslContext();
    }

    private HttpUrlConnectionMessageSender warehouseSender(PartnerProperties.Warehouse config, SSLContext ssl) {
        var sender = new HttpUrlConnectionMessageSender() {
            @Override
            protected void prepareConnection(HttpURLConnection connection) throws IOException {
                super.prepareConnection(connection);
                connection.setInstanceFollowRedirects(false);
                if (ssl != null) {
                    ((HttpsURLConnection) connection).setSSLSocketFactory(ssl.getSocketFactory());
                }
                if (config.hasCredentials()) {
                    String token = HttpHeaders.encodeBasicAuth(config.getLogin(), config.getPassword(), StandardCharsets.UTF_8);
                    connection.setRequestProperty(HttpHeaders.AUTHORIZATION, "Basic " + token);
                }
            }
        };
        sender.setConnectionTimeout(config.getConnectTimeout());
        sender.setReadTimeout(config.getReadTimeout());
        return sender;
    }

    private WebServiceTemplate warehouseTransport(Jaxb2Marshaller marshaller) {
        return new WebServiceTemplate(marshaller) {
            @Override
            protected boolean hasError(WebServiceConnection connection, WebServiceMessage request) throws IOException {
                if (connection instanceof HttpUrlConnection http) {
                    int status = http.getConnection().getResponseCode();
                    if (status >= 400) {
                        throw new RestClientResponseException("Warehouse request failed", status, "", null, null, null);
                    }
                }
                return super.hasError(connection, request);
            }
        };
    }

    @Bean
    Warehouse warehouseClient(WebServiceTemplate warehouseTemplate,
                              PartnerCalls calls,
                              ObjectProvider<ObservationRegistry> observations) {
        return new WarehouseSoapClient(warehouseTemplate, calls, observations.getIfAvailable(() -> ObservationRegistry.NOOP));
    }
}
