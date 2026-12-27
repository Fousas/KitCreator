# KitCreator

KitCreator is a lightweight Paper 26.2 plugin that adds one protected kit storage chest per Nodes town.

The kit chest is a special ender chest item with plugin data attached to it. Normal ender chests are not affected. When a town leader places the special chest, that town gets a shared kit storage where players can deposit matching kit items, take complete kits, and, if trusted, manage kits and stored items.

## Features

- One shared kit chest per town with up to 9 kits, shown with a floating **Kit & Deposit** name in bold gold.
- Kits work with items at any durability. The most durable copies are handed out first.
- One command updates every stored copy of a custom item after you change it in its plugin.
- Per-kit cooldowns, locks and take allow-lists, plus per-player chest permissions.
- YAML storage for a single server, or MySQL/MariaDB for a network.

## Requirements

- Paper 26.2
- Java 25
- The Nodes plugin installed on the server

## Installation

1. Put the Nodes jar and `KitCreator-1.0.jar` in the server's `plugins` folder.
2. Start the server once to create `plugins/KitCreator/config.yml`.
3. Change the config if needed and restart.

### Upgrading From 1.21.11

Stored items are converted to the new item format when they are loaded, so old stock keeps working.

- Back up `plugins/KitCreator` (and the database in MySQL mode) first. Items saved by 26.2 cannot be read by 1.21.11 again.
- In MySQL mode, upgrade every server that shares the database at the same time.

## Building

The build needs JDK 25 and `libs/nodes.jar`, the Nodes plugin jar that the code compiles against.

```bash
./gradlew build
```

On Windows:

```bat
gradlew.bat build
```

The built plugin jar is created at:

```text
build/libs/KitCreator-1.0.jar
```

## Storage Modes

KitCreator supports both single-server and multi-server storage.

By default, the plugin uses local YAML storage:

```yaml
storage:
  mode: yaml
```

YAML mode stores data in the plugin folder and is best for a single Paper server.

For multi-server networks, change the mode to MySQL/MariaDB:

```yaml
storage:
  mode: mysql
  cache-seconds: 5

  mysql:
    jdbc-url: "jdbc:mariadb://localhost:3306/kitcreator"
    username: "kitcreator"
    password: "change-me"
    table-prefix: "kitcreator_"
    pool-size: 5
```

MySQL mode stores each town's kit chest data in the database and keeps a short in-memory cache on each server. This is meant for cross-server visibility, admin commands from other servers, and preventing a town from receiving another kit chest on a different server. It is not Redis/pubsub; servers refresh from the database on a short interval and on cache misses.

If you already have production data in YAML mode, switch to MySQL only after migrating or re-creating that data. Existing YAML data is not automatically copied into the database.

## Town Kit Chest Flow

1. A town leader runs `/kitchest`.
2. The leader receives one special ender chest item for their town.
3. The chest can only be placed inside the town's home territory/main node.
4. Only one kit chest can be placed per town.
5. Players can open the chest only if Nodes says they have chest access in that land.
6. The leader can relocate the chest through the Relocate button inside the GUI.

A floating **Kit & Deposit** name is shown above the placed chest and disappears when the chest is relocated.

If the placed block is lost or removed without using Relocate, `/kitchest` can give the leader a replacement item while keeping the saved kits and stored items, as long as the saved block is no longer intact.

## GUI Features

The main kit chest GUI shows up to 9 kits plus management buttons.

- Kit buttons: take the selected kit if the storage has every required item and the player is allowed to take it.
- Add Kit: starts chat-based kit creation.
- Delete Kit: opens delete mode.
- Kit Settings: opens lock/public controls for kits.
- Withdraw: opens a paged list of stored items.
- Relocate: removes the placed chest and gives the special chest item back to the town leader.
- Deposit: deposits matching kit items from the player's upper inventory rows.

Deposit scans only the 3 upper inventory rows, not the hotbar, armor, or offhand. It only deposits items that are part of at least one saved kit.

Withdraw gives one stack per click for stackable items, or one item per click for unstackable items. Withdrawals use normal inventory storage slots, including the hotbar, but exclude armor and offhand. Copies with different durability are listed separately, most durable first.

## Kit Creation

A player with Add permission clicks Add Kit and follows chat prompts:

1. Type the kit name.
2. Hold the icon item and type `done`.
3. Type the cooldown in seconds.
4. Arrange the kit items in inventory, armor, and offhand slots.
5. Type `save`.

The kit icon copies only the item's item model/custom model data. The actual kit items are saved as full item snapshots, including item meta and persistent data keys, so custom items keep their data.

Kit lore is generated from the saved snapshot:

```text
x5 Bandages
x1 Sword
```

New kits are public by default. A manager can run `/ks kitallow <kit slot> <player>` to make that kit restricted and allow that player. More players can be added later. The Clear Restrictions button makes the kit public again.

Locked kits cannot be taken by normal players until unlocked. Town leaders and players with Manage permission can still manage and take kits.

## Durability

Items that only differ in durability or anvil repair cost count as the same item for a kit.

- Deposit accepts them at any durability.
- Taking a kit hands out the most durable stored copies first.
- Players receive the stored items as they are, so taking a kit never repairs anything.
- Enchantments, names and everything else still have to match.

Custom durability from item plugins is handled too. The stored number is read as the durability **remaining**, and the item's lore is ignored when matching because it usually shows that number.

## Updating Changed Custom Items

Stored items are full copies, so changing an item in a custom item plugin does not change them by itself. After editing the item:

1. Get the new version of the item from its plugin and hold it in your main hand.
2. Run `/kca item update` to see what would change.
3. Run `/kca item update confirm` within 60 seconds to apply it.

This rewrites every old version with the same custom item id, in the stock and kits of every town. Amounts and durability are kept. Everything else, including enchantments, comes from the new item. Check the preview: it lists the names of the items that will be replaced.

In MySQL mode, run this while players are not using kit chests on other servers.

### Backups

Before applying a change, the plugin writes `plugins/KitCreator/backups/before-item-update-<time>.yml`. In YAML mode you can undo the update by stopping the server and replacing `storages.yml` with that file. This also undoes any deposits and kit takes made after the update.

### How Items Are Recognised

KitCreator reads the data on the item instead of using each plugin's API, so it does not depend on a particular custom item plugin. It recognises keys by name, such as `id`, `type`, `durability` and `uuid`. This has not been tested against every plugin, so check yours once:

1. Hold one of its items and run `/kca item info`.
2. If no custom item id is found, or a durability key is missing, add the key to `config.yml`:

```yaml
custom-items:
  # Keys that say which custom item it is.
  id-keys: []
  # Keys that hold remaining custom durability.
  durability-keys: []
  # Other keys that differ between copies of the same item.
  ignored-keys: []
```

3. Run `/kca reload`.

For an item with no id at all, hold the new version in your main hand and the old one in your off hand, then run `/kca item replace` followed by `/kca item replace confirm`.

## Blocked Kit Items

Kits cannot contain:

- Ores
- Raw ore items and raw ore blocks
- Ingots, nuggets, and common ore resources
- Ore/resource blocks such as diamond blocks, emerald blocks, iron blocks, and similar
- Storage items such as chests, barrels, hoppers, shulker boxes, bundles, droppers, dispensers, furnaces, brewing stands, chest minecarts, hopper minecarts, and container block items

This prevents kits from becoming a way to duplicate currency/resources or hide extra inventories inside kit snapshots.

## Player Commands

| Command | Description |
| --- | --- |
| `/kitchest` | Gives the town leader their town's special kit chest item. |
| `/kitstorage` or `/ks` | Shows kit storage permission help. |
| `/ks allow <player> <add\|delete\|manage\|withdraw\|all>` | Grants a trusted player kit chest permissions. |
| `/ks deny <player> <add\|delete\|manage\|withdraw\|all>` | Removes trusted permissions. |
| `/ks access` | Lists trusted players and their permissions for the targeted kit chest. |
| `/ks kitallow <kit slot 1-9> <player>` | Restricts a kit and allows that player to take it. |
| `/ks kitdeny <kit slot 1-9> <player>` | Removes that player from the kit's take allow-list. |
| `/ks kitaccess <kit slot 1-9>` | Shows whether a kit is public, restricted, or locked. |

For `/ks` commands, the player must look at their town's kit chest within 6 blocks and must be the town leader or have Manage permission.

## Admin Commands

Admin root command:

```text
/kitcreatoradmin
/kca
```

| Command | Description |
| --- | --- |
| `/kca list` | Lists registered kit storages. |
| `/kca inspect [town]` | Shows storage state for the targeted chest or a town. |
| `/kca recover <town> <online player>` | Gives a missing/unplaced kit chest item to an online player. |
| `/kca repair <town>` | Clears a broken saved chest location so the chest can be placed again. |
| `/kca open <town>` | Opens a read-only admin view of a town's kit storage. |
| `/kca kits <town>` | Lists kits in a town storage. |
| `/kca lock <town> <kit slot>` | Locks a kit. |
| `/kca unlock <town> <kit slot>` | Unlocks a kit. |
| `/kca public <town> <kit slot>` | Clears take restrictions and makes a kit public. |
| `/kca cooldown reset <town> <kit slot> <player\|all>` | Resets kit cooldowns. |
| `/kca trust list <town>` | Lists trusted kit chest permissions. |
| `/kca trust grant <town> <player> <add\|delete\|manage\|withdraw\|all>` | Grants trusted permissions. |
| `/kca trust revoke <town> <player> <add\|delete\|manage\|withdraw\|all>` | Removes trusted permissions. |
| `/kca item info` | Shows the custom item keys found on the held item. |
| `/kca item update [confirm]` | Updates all stored copies of the held custom item to this version. |
| `/kca item replace [confirm]` | Replaces the item in your off hand with the one in your main hand, everywhere. |
| `/kca reload` | Reloads storage data and the `custom-items` settings. Other config changes need a restart. |
| `/kca save` | Forces storage data to save. |

## Permissions

| Permission | Default | Description |
| --- | --- | --- |
| `kitcreator.command.kitchest` | true | Allows using `/kitchest`. The command still requires the player to be the town leader. |
| `kitcreator.command.kitstorage` | true | Allows using `/kitstorage` and `/ks`. Actual management still requires town leader or Manage access. |
| `kitcreator.command.admin` | op | Allows seeing `/kca` help. |
| `kitcreator.admin.*` | op | Grants all KitCreator admin permissions. |
| `kitcreator.admin.inspect` | op | Allows inspecting kit storage state. |
| `kitcreator.admin.list` | op | Allows listing registered kit storages. |
| `kitcreator.admin.reload` | op | Allows reloading storage data. |
| `kitcreator.admin.save` | op | Allows forcing storage data to save. |
| `kitcreator.admin.recover` | op | Allows recovering missing kit chest items. |
| `kitcreator.admin.open` | op | Allows opening read-only admin storage GUI. |
| `kitcreator.admin.repair` | op | Allows repairing broken saved chest locations. |
| `kitcreator.admin.kits` | op | Allows listing kits in a town. |
| `kitcreator.admin.lock` | op | Allows locking kits. |
| `kitcreator.admin.unlock` | op | Allows unlocking kits. |
| `kitcreator.admin.public` | op | Allows clearing kit take restrictions. |
| `kitcreator.admin.trust` | op | Allows editing trusted kit chest permissions. |
| `kitcreator.admin.cooldown` | op | Allows resetting kit cooldowns. |
| `kitcreator.admin.items` | op | Allows using the `/kca item` commands. |

## Trusted Kit Chest Permissions

These are stored per town and persist across restarts:

| Access | What it allows |
| --- | --- |
| `add` | Add new kits. |
| `delete` | Delete kits. |
| `manage` | Manage kit settings, kit take allow-lists, locks, and restrictions. |
| `withdraw` | Withdraw stored items from the chest. |
| `all` | Grants all trusted permissions. |

Town leaders automatically have every trusted kit chest permission for their own town.

All players who can open the chest can use Deposit. Withdraw is separate and requires town leader or trusted Withdraw access.

## Safety Notes

- The kit chest block is protected from normal breaking and explosions.
- Relocation preserves all saved kits, cooldowns, trusted permissions, restrictions, and stored item counts.
- Taking a kit removes the required stock before giving the kit and only succeeds if the full kit can fit.
- Kit cooldowns are tracked per player and per kit.
- Plugin messages are rate-limited to avoid chat spam.
- Data saves are batched and run asynchronously where safe.
