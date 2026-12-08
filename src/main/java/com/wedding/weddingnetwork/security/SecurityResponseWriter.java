package com.wedding.weddingnetwork.security;

import com.wedding.weddingnetwork.config.TraceIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.time.LocalDateTime;

public final class SecurityResponseWriter {

    private SecurityResponseWriter() {
    }

    public static void writeError(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        String traceId = MDC.get(TraceIdFilter.TRACE_ID_KEY);
        if (traceId == null) {
            traceId = "";
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        String json = String.format(
                "{\"timestamp\":\"%s\",\"status\":%d,\"error\":\"%s\",\"message\":\"%s\",\"traceId\":\"%s\"}",
                LocalDateTime.now(),
                status.value(),
                escape(status.getReasonPhrase()),
                escape(message),
                escape(traceId)
        );
        response.getWriter().write(json);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

