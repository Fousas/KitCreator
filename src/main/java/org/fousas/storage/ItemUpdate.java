package org.fousas.storage;

import java.util.Map;

/**
 * What replacing an item's old versions would change, or did change.
 *
 * @param stored                 old versions found in storage, by display name, with their counts
 * @param kits                   number of kits that contain an old version
 * @param towns                  number of town storages affected
 * @param differentEnchantments  stored items whose enchantments will be replaced by the new version's
 */
public record ItemUpdate(Map<String, Long> stored, int kits, int towns, long differentEnchantments) {
    public boolean empty() {
        return stored.isEmpty() && kits == 0;
    }
}
