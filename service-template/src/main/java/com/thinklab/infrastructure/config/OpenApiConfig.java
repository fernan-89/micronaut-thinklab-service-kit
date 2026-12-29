package com.thinklab.infrastructure.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

/** The head of the OpenAPI document that the build writes from the controllers. */
@OpenAPIDefinition(info = @Info(
        title = "ThinkLab IT Lab Sample Registry",
        version = "v1",
        description = "Service Domain it-lab-sample-registry (Control Record: LabSample). An error is an RFC 7807 problem document; a conflict of state is a 409."))
public final class OpenApiConfig {

    private OpenApiConfig() {
    }
}
