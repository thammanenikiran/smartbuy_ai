package com.smartbuy.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartbuy.dto.response.ApiErrorResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationEntryPoint.class);

    private final ObjectMapper objectMapper;

    public JwtAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException, ServletException {

        String cid = MDC.get(RequestCorrelationFilter.MDC_KEY);
        String traceId = (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
        log.warn("Unauthorized request [traceId={}, method={}, path={}]",
                traceId, request.getMethod(), request.getRequestURI());

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiErrorResponse error = new ApiErrorResponse(
                "UNAUTHORIZED",
                "Full authentication is required to access this resource",
                List.of(authException.getMessage() != null ? authException.getMessage() : "Unauthorized"),
                traceId
        );

        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
