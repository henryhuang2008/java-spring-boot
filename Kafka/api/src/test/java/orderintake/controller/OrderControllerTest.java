package orderintake.controller;

import orderintake.component.OrderAdmission;
import orderintake.component.KafkaBacklogMonitor;
import orderintake.producer.OrderPublisher;


import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OrderController.class)
class OrderControllerTest {
    private static final String VALID_ORDER = """
            {"orderId":"2e347947-849e-4f0c-955d-08a076db1d67", "customerId":"customer-1", "amount":12.50, "currency":"USD"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderPublisher publisher;

    @MockitoBean
    private OrderAdmission admission;

    @MockitoBean
    private KafkaBacklogMonitor backlogMonitor;

    @MockitoBean
    private orderintake.repository.CapacityStore capacityStore;

    @MockitoBean
    private orderintake.repository.ReplayAuditStore replayAuditStore;

    @MockitoBean
    private orderintake.service.CapacityManager capacityManager;

    @MockitoBean
    private orderintake.service.OrderReplayService replayService;

    @Test
    void acceptsAfterPublisherReturns() throws Exception {
        when(admission.isOpen()).thenReturn(true);
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(VALID_ORDER))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("accepted"));
    }

    @Test
    void rejectsInvalidSubmission() throws Exception {
        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":null,\"customerId\":\"\",\"amount\":0,\"currency\":\"usd\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsRetryableErrorWhenPublicationFails() throws Exception {
        when(admission.isOpen()).thenReturn(true);
        doThrow(new ExecutionException(new IllegalStateException("broker unavailable")))
                .when(publisher).publish(any());

        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(VALID_ORDER))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void returnsRetryableErrorWhenConfirmationTimesOut() throws Exception {
        when(admission.isOpen()).thenReturn(true);
        doThrow(new TimeoutException("confirmation timed out")).when(publisher).publish(any());

        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(VALID_ORDER))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void returnsRetryableErrorWhenAdmissionIsClosed() throws Exception {
        when(admission.isOpen()).thenReturn(false);

        mockMvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(VALID_ORDER))
                .andExpect(status().isServiceUnavailable());

        verifyNoInteractions(publisher);
    }
}
