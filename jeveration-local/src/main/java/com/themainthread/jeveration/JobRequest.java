package com.themainthread.jeveration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public sealed interface JobRequest {
    Operation operation();

    record Render(@NotBlank String prompt, @NotNull @PositiveOrZero Long seed) implements JobRequest {
        @Override
        public Operation operation() {
            return Operation.RENDER;
        }
    }

    record Segment(@NotNull @Pattern(regexp = "room-1", message = "must be room-1") String assetId) implements JobRequest {
        @Override
        public Operation operation() {
            return Operation.SEGMENT;
        }
    }

    enum Operation {
        RENDER("render", "render.png", 512, 512),
        SEGMENT("segment", "classes.png", 384, 288);

        final String path;
        final String pngName;
        final int width;
        final int height;

        Operation(String path, String pngName, int width, int height) {
            this.path = path;
            this.pngName = pngName;
            this.width = width;
            this.height = height;
        }
    }
}
