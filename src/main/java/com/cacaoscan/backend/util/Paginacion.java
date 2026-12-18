package com.cacaoscan.backend.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** Acota la página pedida por el cliente para que nadie pueda solicitar miles de filas de una vez. */
public final class Paginacion {

    public static final int MAX_PAGE_SIZE = 50;

    private Paginacion() {
    }

    public static PageRequest de(int page, int size) {
        return de(page, size, Sort.unsorted());
    }

    public static PageRequest de(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE), sort);
    }
}
