package com.commerce.catalog.common.dto.response;

import org.springframework.data.domain.Page;

import java.util.List;

public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {

//    public static <T> T getValue(T value)
//               │  │          │
//               │  │          └── Parameter type
//               │  └───────────── Return type
//               └──────────────── Declares generic type T
//1. What does `<T>` at the beginning mean?
//It tells Java:
//
//"Hey Java, this method uses a generic type called T. The actual type will be determined when someone calls this method."
//
//
//so i can say <T> here is just telling Java that we are introducting T which is a generic in this function
    public static <T> PageResponse<T> from (Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements() ,
                page.getTotalPages() ,
                page.hasNext(),
                page.hasPrevious());
    }

}


//Note (ek-ek line)
//
//  - of → raw values se create karo (List.of(1,2,3), ErrorResponse.of(404, ...))
//  - from → existing object se derive/convert karo (Date.from(instant), PageResponse.from(springPage))
//
//  Bonus one-liners (same family — agar notes mein poora set rakhna chahta)
//
//  - valueOf → string/primitive parse karo (Integer.valueOf("42"))
//  - copyOf → existing collection ki immutable copy (List.copyOf(list))
//  - getInstance → cached/singleton return (Calendar.getInstance())
//  - newInstance → always naya object, no caching (Array.newInstance(...))
//
