package com.tomato.live.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public class CreateOrderRequest {
    @com.fasterxml.jackson.annotation.JsonAlias("restaurant_id")
    @NotBlank(message = "restaurantId is required")
    public String restaurantId;

    @NotNull(message = "total is required")
    @DecimalMin(value = "0.0", inclusive = false, message = "total must be > 0")
    public BigDecimal total;

    @DecimalMin("-85.0") @jakarta.validation.constraints.DecimalMax("85.0")
    public Double lat;
    @DecimalMin("-180.0") @jakarta.validation.constraints.DecimalMax("180.0")
    public Double lng;
}