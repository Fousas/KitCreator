package org.fousas.model;

import java.util.UUID;

public final class KitCreationSession {
    public enum Step {
        NAME,
        ICON,
        COOLDOWN,
        SAVE
    }

    private final UUID townId;
    private Step step = Step.NAME;
    private String name;
    private String iconBase64;
    private int cooldownSeconds;

    public KitCreationSession(UUID townId) {
        this.townId = townId;
    }

    public UUID townId() {
        return townId;
    }

    public Step step() {
        return step;
    }

    public void step(Step step) {
        this.step = step;
    }

    public String name() {
        return name;
    }

    public void name(String name) {
        this.name = name;
    }

    public String iconBase64() {
        return iconBase64;
    }

    public void iconBase64(String iconBase64) {
        this.iconBase64 = iconBase64;
    }

    public int cooldownSeconds() {
        return cooldownSeconds;
    }

    public void cooldownSeconds(int cooldownSeconds) {
        this.cooldownSeconds = cooldownSeconds;
    }
}
