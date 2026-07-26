package org.fousas.model;

public record KitItem(int slot, String itemBase64) {
    public static final int FLOATING_SLOT = -1;
    public static final int BOOTS_SLOT = 36;
    public static final int LEGGINGS_SLOT = 37;
    public static final int CHESTPLATE_SLOT = 38;
    public static final int HELMET_SLOT = 39;
    public static final int OFFHAND_SLOT = 40;

    public boolean floating() {
        return slot < 0;
    }
}
