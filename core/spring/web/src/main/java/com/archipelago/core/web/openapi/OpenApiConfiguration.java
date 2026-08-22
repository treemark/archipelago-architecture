package com.archipelago.core.web.openapi;

import io.swagger.v3.oas.models.Operation;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;

/**
 * turning this off for now
 */
//@Configuration
public class OpenApiConfiguration {

    @Bean
    OperationCustomizer tagByController() {
        return (Operation operation, HandlerMethod handlerMethod) -> {
            String controllerName =
                handlerMethod.getBeanType().getSimpleName();

            operation.addTagsItem(controllerName);
            return operation;
        };
    }
}