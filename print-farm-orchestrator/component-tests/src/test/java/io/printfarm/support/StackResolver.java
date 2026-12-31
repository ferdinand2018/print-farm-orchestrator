package io.printfarm.support;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;

final class StackResolver implements ParameterResolver, AfterEachCallback {

    private static final ExtensionContext.Namespace SUITE = ExtensionContext.Namespace.create(StackResolver.class);

    @Override
    public boolean supportsParameter(ParameterContext parameter,
                                     ExtensionContext context) {
        return parameter.getParameter().getType() == ComponentSuite.class;
    }

    @Override
    public ComponentSuite resolveParameter(ParameterContext parameter,
                                           ExtensionContext context) {
        return context.getRoot().getStore(SUITE).getOrComputeIfAbsent(
                ComponentSuite.class, ignored -> new ComponentSuite(), ComponentSuite.class);
    }

    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        // This callback runs after @AfterEach has verified WireMock and closed the test clients.
        var suite = context.getRoot().getStore(SUITE).get(ComponentSuite.class, ComponentSuite.class);
        if (suite != null) {
            suite.finish(context.getExecutionException().isPresent());
        }
    }
}
