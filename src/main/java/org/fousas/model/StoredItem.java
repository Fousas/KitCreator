package org.fousas.model;

public final class StoredItem {
    private final String itemBase64;
    private long amount;

    public StoredItem(String itemBase64, long amount) {
        this.itemBase64 = itemBase64;
        this.amount = amount;
    }

    public String itemBase64() {
        return itemBase64;
    }

    public long amount() {
        return amount;
    }

    public void add(long added) {
        amount += added;
    }

    public void remove(long removed) {
        amount -= removed;
    }

    public boolean empty() {
        return amount <= 0L;
    }
}
