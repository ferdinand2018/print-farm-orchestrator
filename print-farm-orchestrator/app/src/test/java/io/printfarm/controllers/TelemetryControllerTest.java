package io.printfarm.controllers;

import io.printfarm.aop.ErrorResponses;
import io.printfarm.aop.RequestErrorAdvice;
import io.printfarm.mapper.TelemetryMapper;
import io.printfarm.service.TelemetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TelemetryControllerTest {

    private static final String READING = """
            {"version":1,"source":"gateway","eventId":"0bdbaabf-6eab-4424-be86-ef28b3a3c067",
             "printerId":"P1","sequence":3,"recordedAt":"2026-01-01T15:00:00+03:00","kind":"READING",
             "bedC":55.0,"nozzleC":205.5}
            """;

    private final TelemetryService service = mock(TelemetryService.class);
    private final MockEnvironment settings = new MockEnvironment().withProperty("app.demo.enabled", "true");
    private MockMvc mvc;

    @BeforeEach
    void configureMvc() {
        var controller = new TelemetryController(service, Mappers.getMapper(TelemetryMapper.class), settings);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RequestErrorAdvice(new ErrorResponses()))
                .build();
    }

    @Test
    void acceptsDemoReadingAndConvertsToUtc() throws Exception {
        mvc.perform(post("/api/v1/telemetry/simulate")
                        .contentType(MediaType.APPLICATION_JSON).content(READING))
                .andExpect(status().isNoContent());

        verify(service).accept(org.mockito.ArgumentMatchers.argThat(event ->
                event.recordedAt().toString().equals("2026-01-01T12:00:00Z") && event.nozzleC() == 205.5));
    }

    @Test
    void doesNotAllowSimulationWhenLiveStorageIsEnabled() throws Exception {
        settings.setProperty("app.telemetry.enabled", "true");
        mvc.perform(post("/api/v1/telemetry/simulate")
                        .contentType(MediaType.APPLICATION_JSON).content(READING))
                .andExpect(status().isNotFound());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsMalformedBodyAndMissingQueryParameterBeforeCallingService() throws Exception {
        mvc.perform(post("/api/v1/telemetry/simulate").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        mvc.perform(get("/api/v1/telemetry/P1").param("to", "2026-01-01T10:00:00Z"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(service);
    }
}
