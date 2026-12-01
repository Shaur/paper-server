package org.home.paper.server.dto

import jakarta.validation.constraints.NotBlank

data class CreateMetaRequest(
    @field:NotBlank val title: String,
    @field:NotBlank val number: String
)
