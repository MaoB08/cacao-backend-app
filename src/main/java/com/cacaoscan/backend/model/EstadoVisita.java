package com.cacaoscan.backend.model;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum EstadoVisita {
    PROGRAMADA,
    EN_CURSO,
    COMPLETADA,
    CANCELADA,
    REPROGRAMADA;

    /** Convierte el filtro recibido por la API; sin valores equivale a todos los estados. */
    public static Set<EstadoVisita> filtro(List<String> nombres) {
        Set<EstadoVisita> estados = EnumSet.noneOf(EstadoVisita.class);
        if (nombres != null) {
            for (String nombre : nombres) {
                if (nombre.isBlank()) continue;
                try {
                    estados.add(valueOf(nombre.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Estado no válido: " + nombre);
                }
            }
        }
        return estados.isEmpty() ? EnumSet.allOf(EstadoVisita.class) : estados;
    }
}
