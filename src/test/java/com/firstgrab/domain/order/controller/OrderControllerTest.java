package com.firstgrab.domain.order.controller;

import com.firstgrab.domain.order.controller.dto.OrderRequestDTO;
import com.firstgrab.domain.order.service.OrderRequestService;
import com.firstgrab.global.config.SecurityConfig;
import com.firstgrab.global.exception.ConflictException;
import com.firstgrab.global.exception.ForbiddenException;
import com.firstgrab.global.exception.ServiceUnavailableException;
import com.firstgrab.global.jwt.JwtProvider;
import com.firstgrab.global.security.CustomAccessDeniedHandler;
import com.firstgrab.global.security.CustomAuthenticationEntryPoint;
import com.firstgrab.support.WithMockUserId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import static com.firstgrab.global.exception.ErrorMessage.NOT_ADMITTED;
import static com.firstgrab.global.exception.ErrorMessage.SOLD_OUT;
import static com.firstgrab.global.exception.ErrorMessage.STOCK_NOT_FOUND;
import static com.firstgrab.global.exception.ErrorMessage.UNAUTHORIZED_ACCESS;
import static com.firstgrab.global.response.ApiResponse.ORDER_ACCEPTED;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({SecurityConfig.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class})
class OrderControllerTest {

    private static final Long EVENT_ID = 1L;
    private static final Long USER_ID = 1L;
    private static final int QUANTITY = 2;
    private static final String ORDER_ID = "order-id";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderRequestService orderRequestService;

    @MockitoBean
    private JwtProvider jwtProvider;

    @Test
    @WithMockUserId
    @DisplayName("주문 요청 성공")
    void requestSuccess() throws Exception {
        when(orderRequestService.request(EVENT_ID, USER_ID, QUANTITY)).thenReturn(ORDER_ID);

        mockMvc.perform(orderRequest(toJson(QUANTITY)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value(202))
                .andExpect(jsonPath("$.message").value(ORDER_ACCEPTED))
                .andExpect(jsonPath("$.data.orderId").value(ORDER_ID));
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requestUnauthorized() throws Exception {
        mockMvc.perform(orderRequest(toJson(QUANTITY)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHORIZED_ACCESS));

        verifyNoInteractions(orderRequestService);
    }

    @Test
    @WithMockUserId
    @DisplayName("수량이 0이면 400")
    void requestInvalidQuantity() throws Exception {
        mockMvc.perform(orderRequest(toJson(0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(orderRequestService);
    }

    @Test
    @WithMockUserId
    @DisplayName("수량이 없으면 400")
    void requestMissingQuantity() throws Exception {
        mockMvc.perform(orderRequest("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(orderRequestService);
    }

    @Test
    @WithMockUserId
    @DisplayName("입장하지 않았으면 403")
    void requestNotAdmitted() throws Exception {
        when(orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .thenThrow(new ForbiddenException(NOT_ADMITTED));

        mockMvc.perform(orderRequest(toJson(QUANTITY)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(NOT_ADMITTED));
    }

    @Test
    @WithMockUserId
    @DisplayName("재고가 부족하면 409")
    void requestSoldOut() throws Exception {
        when(orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .thenThrow(new ConflictException(SOLD_OUT));

        mockMvc.perform(orderRequest(toJson(QUANTITY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(SOLD_OUT));
    }

    @Test
    @WithMockUserId
    @DisplayName("재고 키가 없으면 503")
    void requestStockNotFound() throws Exception {
        when(orderRequestService.request(EVENT_ID, USER_ID, QUANTITY))
                .thenThrow(new ServiceUnavailableException(STOCK_NOT_FOUND));

        mockMvc.perform(orderRequest(toJson(QUANTITY)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(STOCK_NOT_FOUND));
    }

    private MockHttpServletRequestBuilder orderRequest(String body) {
        return post("/api/events/{eventId}/orders", EVENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String toJson(int quantity) {
        return new ObjectMapper().writeValueAsString(new OrderRequestDTO(quantity));
    }
}