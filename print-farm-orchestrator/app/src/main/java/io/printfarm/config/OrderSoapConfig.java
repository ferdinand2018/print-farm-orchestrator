package io.printfarm.config;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.soap.orders.OrderMessages;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.config.annotation.WsConfigurer;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.server.endpoint.SoapFaultDefinition;
import org.springframework.ws.soap.server.endpoint.SoapFaultMappingExceptionResolver;
import org.springframework.ws.soap.server.endpoint.interceptor.PayloadValidatingInterceptor;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Properties;

@Configuration(proxyBeanMethods = false)
public class OrderSoapConfig {

    @Bean
    XsdSchema ordersSchema() {
        return new SimpleXsdSchema(new ClassPathResource("wsdl/orders.xsd"));
    }

    @Bean(name = "orders")
    DefaultWsdl11Definition ordersDefinition(XsdSchema ordersSchema) {
        var wsdl = new DefaultWsdl11Definition();
        wsdl.setSchema(ordersSchema);
        wsdl.setPortTypeName("PrintOrdersPort");
        wsdl.setLocationUri("/ws");
        wsdl.setTargetNamespace(OrderMessages.NAMESPACE);
        return wsdl;
    }

    @Bean
    PayloadValidatingInterceptor orderValidator(XsdSchema ordersSchema) {
        var validator = new PayloadValidatingInterceptor();
        validator.setXsdSchema(ordersSchema);
        validator.setValidateRequest(true);
        validator.setValidateResponse(true);
        return validator;
    }

    @Bean
    WsConfigurer orderInterceptors(PayloadValidatingInterceptor orderValidator) {
        return new WsConfigurer() {
            @Override
            public void addInterceptors(List<EndpointInterceptor> interceptors) {
                interceptors.add(orderValidator);
            }
        };
    }

    @Bean
    SoapFaultMappingExceptionResolver orderFaultResolver() {
        var errors = new Properties();
        errors.setProperty(IllegalArgumentException.class.getName(), "CLIENT,Invalid order");
        errors.setProperty(DateTimeParseException.class.getName(), "CLIENT,Invalid dueAt offset");
        errors.setProperty(IllegalStateException.class.getName(), "CLIENT,Order conflict");
        errors.setProperty(NoSuchElementException.class.getName(), "CLIENT,Order not found");

        var fallback = new SoapFaultDefinition();
        fallback.setFaultCode(SoapFaultDefinition.SERVER);
        fallback.setFaultStringOrReason("Order processing failed");

        var resolver = new SoapFaultMappingExceptionResolver() {
            @Override
            protected SoapFaultDefinition getFaultDefinition(Object endpoint, Exception exception) {
                if (exception instanceof ApplicationException failure) {
                    var fault = new SoapFaultDefinition();
                    fault.setFaultCode(failure.getStatus() < 500 ? SoapFaultDefinition.CLIENT : SoapFaultDefinition.SERVER);
                    fault.setFaultStringOrReason(failure.getErrorCode().getDescription());
                    fault.setLocale(Locale.ENGLISH);
                    return fault;
                }
                return super.getFaultDefinition(endpoint, exception);
            }
        };
        resolver.setExceptionMappings(errors);
        resolver.setDefaultFault(fallback);
        resolver.setOrder(-1);
        return resolver;
    }
}
