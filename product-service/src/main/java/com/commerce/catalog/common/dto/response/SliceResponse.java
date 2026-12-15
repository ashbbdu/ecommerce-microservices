package com.commerce.catalog.common.dto.response;

import org.springframework.data.domain.Slice;

import java.util.List;

public record  SliceResponse <T> (
        List<T> content,
        int page,
        int size,
        boolean hasNext,
        boolean hasPrevious
) {
    public static <T> SliceResponse <T> from (Slice<T> slice) {
      return new SliceResponse<>(
              slice.getContent(),
              slice.getNumber(),
              slice.getSize(),
              slice.hasNext(),
              slice.hasPrevious()
      );
    }
}
