package org.fousas.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum KitAccess {
    ADD,
    DELETE,
    MANAGE,
    WITHDRAW;

    public static Optional<KitAccess> fromInput(String input) {
        String normalized = input.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(access -> access.name().equals(normalized))
                .findFirst();
    }
}
