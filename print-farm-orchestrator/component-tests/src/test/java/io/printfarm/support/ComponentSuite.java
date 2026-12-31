package io.printfarm.support;

import org.junit.jupiter.api.extension.ExtensionContext;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;

/** The JUnit root owns the stack and one lazily started application. Tests run sequentially. */
final class ComponentSuite implements ExtensionContext.Store.CloseableResource {

    private final ComponentStack stack = ComponentStack.start();

    private TestRun shared;
    private TestRun active;
    private boolean needsReset;

    TestRun begin(boolean isolated,
                  Map<String, String> overrides) throws Exception {
        if (!isolated && !overrides.isEmpty()) {
            throw new IllegalStateException("Application property overrides require @IsolatedApplication");
        }

        // Drain previous work before resetting WireMock, even when switching to an isolated test.
        if (needsReset) {
            active = shared;
            shared.resetData();
            needsReset = false;
        }
        stack.resetCache();
        stack.partners().resetAll();

        if (isolated || shared == null) {
            active = new TestRun(stack);
            active.start(overrides);
            if (!isolated) {
                shared = active;
            }
        } else {
            active = shared;
        }
        return active;
    }

    void finish(boolean failed) throws Exception {
        TestRun completed = active;
        active = null;
        if (completed == null) {
            return;
        }
        if (completed == shared && !failed) {
            needsReset = true;
            return;
        }

        // An unexpected failure can leave a circuit open or background work in flight.
        if (completed == shared) {
            shared = null;
            needsReset = false;
        }
        completed.close();
    }

    @Override
    public void close() {
        assertAll("Component suite cleanup",
                () -> {
                    if (shared != null) {
                        shared.close();
                    }
                },
                stack::close);
    }
}
