package org.fousas;

import org.bukkit.plugin.java.JavaPlugin;
import org.fousas.commands.KitAdminCommand;
import org.fousas.commands.KitChestCommand;
import org.fousas.commands.KitStorageCommand;
import org.fousas.gui.StorageGui;
import org.fousas.hooks.NodesHook;
import org.fousas.listeners.KitStorageListener;
import org.fousas.storage.KitStorageService;
import org.fousas.util.KitChestItemFactory;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.incendo.cloud.paper.util.sender.PaperSimpleSenderMapper;
import org.incendo.cloud.paper.util.sender.Source;

public final class KitCreatorPlugin extends JavaPlugin {

    private KitStorageService storageService;
    private PaperCommandManager<Source> commandManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        NodesHook nodesHook = new NodesHook(getLogger());
        try {
            storageService = new KitStorageService(this);
        } catch (RuntimeException exception) {
            getLogger().severe("Could not initialize KitCreator storage: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        storageService.load();

        KitChestItemFactory itemFactory = new KitChestItemFactory(this);
        StorageGui storageGui = new StorageGui();
        KitStorageListener listener = new KitStorageListener(this, storageService, storageGui, itemFactory, nodesHook);
        getServer().getPluginManager().registerEvents(listener, this);

        commandManager = PaperCommandManager.builder(PaperSimpleSenderMapper.simpleSenderMapper())
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(this);
        new KitChestCommand(storageService, itemFactory, nodesHook).register(commandManager);
        new KitStorageCommand(storageService, itemFactory, nodesHook).register(commandManager);
        new KitAdminCommand(storageService, itemFactory, nodesHook, storageGui).register(commandManager);
    }

    @Override
    public void onDisable() {
        if (storageService != null) {
            storageService.saveSync();
            storageService.close();
        }
    }
}
