package org.fousas.model;

import java.util.EnumSet;

public final class TrustedPlayer {
    private String name;
    private final EnumSet<KitAccess> permissions;

    public TrustedPlayer(String name) {
        this(name, EnumSet.noneOf(KitAccess.class));
    }

    public TrustedPlayer(String name, EnumSet<KitAccess> permissions) {
        this.name = name;
        this.permissions = permissions.isEmpty() ? EnumSet.noneOf(KitAccess.class) : EnumSet.copyOf(permissions);
    }

    public String name() {
        return name;
    }

    public void name(String name) {
        this.name = name;
    }

    public EnumSet<KitAccess> permissions() {
        return permissions;
    }
}
