package com.recommend.api.model.dto;

import lombok.Data;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * User behavior event accepted by the demo API and forwarded to the event layer.
 */
@Data
public class BehaviorEventRequest {
    @NotBlank
    @Size(max = 128)
    @Pattern(regexp = "[A-Za-z0-9_.-]+")
    private String userId;
    @NotNull
    @Positive
    private Integer productId;
    @NotBlank
    @Pattern(regexp = "browse|click|collect|purchase|dislike|recommend_click")
    private String action;
    @Size(max = 64)
    @Pattern(regexp = "[A-Za-z0-9_.-]+")
    private String scene;
    @Positive
    private Long timestamp;
}
