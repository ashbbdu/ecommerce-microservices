package com.commerce.catalog.common.dto.response;

import org.slf4j.MDC;

import java.time.Instant;
import java.util.Map;

public record ErrorResponse (
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String , String> fieldErrors,
        String correlationId

        ) {

    public static ErrorResponse of (int status , String error , String message , String path) {
        return new ErrorResponse(Instant.now() , status , error , message , path, null , MDC.get("correlationId"));
    }

    public static ErrorResponse of (int status , String error , String message , String path ,  Map<String , String> fieldErrors) {
        return new ErrorResponse(Instant.now() , status , error , message , path, fieldErrors , MDC.get("correlationId"));
    }

}
