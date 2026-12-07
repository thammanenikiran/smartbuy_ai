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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Component
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(JwtAccessDeniedHandler.class);

    private final ObjectMapper objectMapper;

    public JwtAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException, ServletException {

        String cid = MDC.get(RequestCorrelationFilter.MDC_KEY);
        String traceId = (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
        log.warn("Forbidden access [traceId={}, method={}, path={}]",
                traceId, request.getMethod(), request.getRequestURI());

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiErrorResponse error = new ApiErrorResponse(
                "ACCESS_DENIED",
                "Access denied: you do not have permission to access this resource",
                List.of("Access denied"),
                traceId
        );

        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
