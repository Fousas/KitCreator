package org.fousas;

import org.bukkit.plugin.java.JavaPlugin;
import org.fousas.commands.KitAdminCommand;
import org.fousas.commands.KitChestCommand;
import org.fousas.commands.KitItemCommand;
import org.fousas.commands.KitStorageCommand;
import org.fousas.display.KitChestLabels;
import org.fousas.gui.StorageGui;
import org.fousas.hooks.NodesHook;
import org.fousas.listeners.KitStorageListener;
import org.fousas.storage.KitStorageService;
import org.fousas.util.ItemMatcher;
import org.fousas.util.KitChestItemFactory;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.incendo.cloud.paper.util.sender.PaperSimpleSenderMapper;
import org.incendo.cloud.paper.util.sender.Source;

public final class KitCreatorPlugin extends JavaPlugin {

    private KitStorageService storageService;
    private KitChestLabels chestLabels;
    private PaperCommandManager<Source> commandManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        NodesHook nodesHook = new NodesHook(getLogger());
        ItemMatcher matcher = new ItemMatcher(this);
        try {
            storageService = new KitStorageService(this, matcher);
        } catch (RuntimeException exception) {
            getLogger().severe("Could not initialize KitCreator storage: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        storageService.load();

        KitChestItemFactory itemFactory = new KitChestItemFactory(this);
        StorageGui storageGui = new StorageGui(matcher);
        KitStorageListener listener = new KitStorageListener(this, storageService, storageGui, itemFactory, nodesHook);
        getServer().getPluginManager().registerEvents(listener, this);

        commandManager = PaperCommandManager.builder(PaperSimpleSenderMapper.simpleSenderMapper())
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(this);
        new KitChestCommand(storageService, itemFactory, nodesHook).register(commandManager);
        new KitStorageCommand(storageService, itemFactory, nodesHook).register(commandManager);
        new KitAdminCommand(storageService, itemFactory, nodesHook, storageGui).register(commandManager);
        new KitItemCommand(storageService, matcher).register(commandManager);

        chestLabels = new KitChestLabels(this, storageService, itemFactory);
        chestLabels.start();
    }

    @Override
    public void onDisable() {
        if (chestLabels != null) {
            chestLabels.stop();
        }
        if (storageService != null) {
            storageService.saveSync();
            storageService.close();
        }
    }
}
