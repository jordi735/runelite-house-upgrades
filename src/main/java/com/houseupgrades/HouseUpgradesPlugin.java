package com.houseupgrades;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemContainer;
import net.runelite.api.Scene;
import net.runelite.api.ScriptEvent;
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.events.AccountHashChanged;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GroundObjectDespawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WorldChanged;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import net.runelite.api.gameval.DBTableID.PohRoom;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfile;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
    name = "House Upgrades",
    description = "Highlight furniture upgrades and plan their materials in your player-owned house",
    tags = {"construction", "furniture", "poh"}
)
public class HouseUpgradesPlugin extends Plugin
{
    @Inject
    private Client client;

    @Inject
    private ClientThread clientThread;

    @Inject
    private HouseUpgradesConfig config;

    @Inject
    private HouseScene houseScene;

    @Inject
    private HouseUpgradesOverlay overlay;

    @Inject
    private OverlayManager overlayManager;

    @Inject
    private HouseUpgradesPanel panel;

    @Inject
    private HouseUpgradesMenu menu;

    @Inject
    private ConfigManager configManager;

    @Inject
    private ClientToolbar clientToolbar;

    @Inject
    private SkillIconManager skillIcons;

    @Inject
    private ItemManager itemManager;

    private final ShoppingList shoppingList = new ShoppingList();
    private final HouseViewerSnapshot houseViewer = new HouseViewerSnapshot();
    private final Map<Skill, Integer> evaluatedLevels = new EnumMap<>(Skill.class);
    private final Map<FurnitureCatalog.Placement, PlacementOptions> evaluatedOptions = new IdentityHashMap<>();
    private Eligibility eligibility;
    private Settings appliedSettings;
    private List<ScannedPlacement> lastScan = List.of();
    private Map<String, List<TileObject>> sceneObjects = Map.of();
    private String scanScope;
    private NavigationButton navigation;
    private volatile Activation activation;
    private Activation clientActivation;
    private UpgradeEngine engine;
    private WorldView viewerWorld;
    private Scene viewerScene;
    private Object[] viewerCompletion;
    // Client events and queued refreshes own these flags on the game thread.
    private boolean sceneDirty = true;
    private boolean optionsDirty = true;
    private boolean scopeDirty = true;
    private boolean inventoryDirty = true;

    @Provides
    HouseUpgradesConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(HouseUpgradesConfig.class);
    }

    @Override
    protected void startUp() throws Exception
    {
        Activation current = new Activation(FurnitureCatalog.load());
        panel.setSelectionListener(this::selectShoppingTarget);
        panel.setBatchSelectionListener(this::selectShoppingTargets);
        panel.setFilterListener(this::setDisplayFilter);
        updateFilterControls();
        panel.update(ShoppingList.Snapshot.EMPTY, 0L);
        navigation = NavigationButton.builder()
            .tooltip("House Upgrades")
            .icon(skillIcons.getSkillImage(Skill.CONSTRUCTION))
            .priority(7)
            .panel(panel)
            .build();
        activation = current;
        overlayManager.add(overlay);
        clientToolbar.addNavigation(navigation);
        clientThread.invokeLater(() -> refresh(current, false));
    }

    @Override
    protected void shutDown()
    {
        Activation previous = activation;
        activation = null;
        overlayManager.remove(overlay);
        if (navigation != null)
        {
            clientToolbar.removeNavigation(navigation);
            navigation = null;
        }
        clientThread.invoke(() ->
        {
            if (previous != null && clientActivation == previous)
            {
                synchronizeActivation(null);
            }
        });
    }

    // A game tick can arrive before ClientThread drains the startup and shutdown callbacks.
    private void synchronizeActivation(Activation current)
    {
        if (clientActivation != current)
        {
            if (clientActivation != null)
            {
                clearPendingViewer();
                houseScene.clear();
                engine = null;
                clearPlan();
            }
            clientActivation = current;
        }
    }

    private Activation currentClientActivation()
    {
        Activation current = activation;
        synchronizeActivation(current);
        return current;
    }

    @Subscribe
    public void onGameTick(GameTick event)
    {
        refresh(activation, false);
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        Activation current = currentClientActivation();
        if (current == null)
        {
            return;
        }
        GameState state = event.getGameState();
        inventoryDirty = true;
        if (state != GameState.LOGGED_IN)
        {
            clearPendingViewer();
            houseScene.clear();
            sceneObjects = Map.of();
            current.highlights = List.of();
            if (state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR)
            {
                clearPlan();
            }
            publishPlan(current, shoppingList.update(houseScene.generation(), false, List.of(), this::materialName));
        }
        scopeDirty = true;
        optionsDirty = true;
    }

    @Subscribe
    public void onItemContainerChanged(ItemContainerChanged event)
    {
        if (event.getContainerId() == InventoryID.INV && currentClientActivation() != null)
        {
            inventoryDirty = true;
        }
    }

    @Subscribe
    public void onVarbitChanged(VarbitChanged event)
    {
        if (currentClientActivation() == null)
        {
            return;
        }
        // Building mode itself is checked on every game tick.
        if ((event.getVarbitId() == VarbitID.POH_BUILDING_MODE || event.getVarpId() == VarPlayerID.POH_DEBUG)
            && client.getVarbitValue(VarbitID.POH_BUILDING_MODE) != 1)
        {
            invalidateHouseViewer();
        }
        if (houseScene.usesTransformVariable(event.getVarbitId(), event.getVarpId()))
        {
            sceneDirty = true;
        }
    }

    @Subscribe
    public void onStatChanged(StatChanged event)
    {
        if (currentClientActivation() == null)
        {
            return;
        }
        Skill skill = event.getSkill();
        Integer checkedLevel = evaluatedLevels.get(skill);
        int level = skill == Skill.CONSTRUCTION ? event.getLevel() : event.getBoostedLevel();
        if (checkedLevel != null && checkedLevel != level)
        {
            optionsDirty = true;
        }
    }

    @Subscribe
    public void onAccountHashChanged(AccountHashChanged event)
    {
        invalidateScope();
    }

    @Subscribe
    public void onWorldChanged(WorldChanged event)
    {
        invalidateScope();
    }

    private void invalidateScope()
    {
        if (currentClientActivation() != null)
        {
            invalidateHouseViewer();
            scopeDirty = true;
        }
    }

    @Subscribe
    public void onScriptPreFired(ScriptPreFired event)
    {
        int script = event.getScriptId();
        if ((script != HouseViewerSnapshot.SET_ROOM_SCRIPT && script != HouseViewerSnapshot.INITIALIZE_SCRIPT)
            || currentClientActivation() == null)
        {
            return;
        }
        ScriptEvent nativeEvent = event.getScriptEvent();
        if (nativeEvent == null)
        {
            return;
        }
        WorldView view = activeViewerWorld();
        Scene scene = view == null ? null : view.getScene();
        if (scene == null)
        {
            clearPendingViewer();
            return;
        }
        if (viewerWorld != view || viewerScene != scene)
        {
            clearPendingViewer();
            viewerWorld = view;
            viewerScene = scene;
        }

        Object[] arguments = nativeEvent.getArguments();
        if (script == HouseViewerSnapshot.SET_ROOM_SCRIPT)
        {
            houseViewer.addRoom(arguments);
        }
        else
        {
            viewerCompletion = arguments == null ? new Object[0] : arguments.clone();
        }
    }

    @Subscribe
    public void onScriptPostFired(ScriptPostFired event)
    {
        if (event.getScriptId() != HouseViewerSnapshot.INITIALIZE_SCRIPT)
        {
            return;
        }
        Activation current = currentClientActivation();
        if (current == null || viewerCompletion == null)
        {
            return;
        }
        try
        {
            if (viewerWorld == null || viewerWorld != activeViewerWorld()
                || viewerScene != viewerWorld.getScene())
            {
                return;
            }
            Widget map = client.getWidget(InterfaceID.PohViewer.MAP);
            if (map == null || map.isHidden())
            {
                return;
            }
            sceneDirty |= houseScene.synchronize(current.catalog);
            Map<HouseViewerSnapshot.RoomPosition, Integer> floors = houseViewer.finish(viewerCompletion,
                houseScene.viewerRoomLayout(), this::viewerRoomType, viewerThroneFloorRows());
            sceneDirty |= houseScene.setViewerThroneFloors(floors);
        }
        finally
        {
            clearPendingViewer();
        }
    }

    @Subscribe
    public void onWidgetClosed(WidgetClosed event)
    {
        if (event.getGroupId() == InterfaceID.POH_VIEWER && currentClientActivation() != null)
        {
            clearPendingViewer();
        }
    }

    private WorldView activeViewerWorld()
    {
        if (client.getGameState() != GameState.LOGGED_IN || client.getVarbitValue(VarbitID.POH_BUILDING_MODE) != 1)
        {
            return null;
        }
        WorldView view = client.getTopLevelWorldView();
        return view != null && view.isInstance() ? view : null;
    }

    private int viewerRoomType(int room)
    {
        try
        {
            Object[] types = client.getDBTableField(room, PohRoom.COL_ROOM_TYPE, 0);
            return types != null && types.length == 1 && types[0] instanceof Integer ? (int) types[0] : -1;
        }
        catch (RuntimeException invalidRow)
        {
            return -1;
        }
    }

    private List<Integer> viewerThroneFloorRows()
    {
        try
        {
            Object[] slots = client.getDBTableField(PohRoom.Row.POH_DUMMY_THRONEROOM, PohRoom.COL_HOTSPOT, 0);
            int floor = PohHotspot.Row.THRONEROOM_CAGE_HOTSPOT;
            if (slots == null || slots.length < 2 || !Integer.valueOf(floor).equals(slots[1]))
            {
                return List.of();
            }
            Object[] builds = client.getDBTableField(floor, PohHotspot.COL_BUILDDATA, 0);
            return builds == null ? List.of()
                : Arrays.stream(builds).map(Integer.class::cast).collect(Collectors.toList());
        }
        catch (RuntimeException invalidRow)
        {
            return List.of();
        }
    }

    private void invalidateHouseViewer()
    {
        clearPendingViewer();
        sceneDirty |= houseScene.setViewerThroneFloors(Map.of());
    }

    private void clearPendingViewer()
    {
        houseViewer.clear();
        viewerWorld = null;
        viewerScene = null;
        viewerCompletion = null;
    }

    @Subscribe
    public void onConfigChanged(ConfigChanged event)
    {
        if (HouseUpgradesConfig.GROUP.equals(event.getGroup()))
        {
            String key = event.getKey();
            scheduleRefresh(HouseUpgradesConfig.SHOW_UPGRADES.equals(key)
                || HouseUpgradesConfig.SHOW_REPLACEMENTS.equals(key) || HouseUpgradesConfig.SHOW_EMPTY_SLOTS.equals(key));
        }
    }

    @Subscribe
    public void onProfileChanged(ProfileChanged event)
    {
        scheduleRefresh(true);
    }

    @Subscribe
    public void onMenuOpened(MenuOpened event)
    {
        Activation current = currentClientActivation();
        if (current != null && houseScene.isActive())
        {
            menu.onMenuOpened(event, current.highlights, slot -> activePlanEntry(current, slot),
                (entry, include) -> setPlanInclusionFromMenu(current, entry, include));
        }
    }

    private void scheduleRefresh(boolean syncControls)
    {
        Activation current = activation;
        if (current == null)
        {
            return;
        }
        if (syncControls && current.filtersQueued.compareAndSet(false, true))
        {
            SwingUtilities.invokeLater(() ->
            {
                current.filtersQueued.set(false);
                if (activation == current)
                {
                    updateFilterControls();
                }
            });
        }
        // Share the client queue with sidebar and menu selections to preserve their order.
        if (current.settingsQueued.compareAndSet(false, true))
        {
            clientThread.invokeLater(() ->
            {
                current.settingsQueued.set(false);
                refresh(current, true);
            });
        }
    }

    private void setDisplayFilter(String key, boolean enabled)
    {
        if (activation != null)
        {
            configManager.setConfiguration(HouseUpgradesConfig.GROUP, key, enabled);
        }
    }

    private void updateFilterControls()
    {
        panel.updateFilters(config.showUpgrades(), config.showReplacements(), config.showEmptyHotspots());
    }

    @Subscribe
    public void onGameObjectSpawned(GameObjectSpawned event)
    {
        onSpawn(event.getGameObject());
    }

    @Subscribe
    public void onGameObjectDespawned(GameObjectDespawned event)
    {
        onDespawn(event.getGameObject());
    }

    @Subscribe
    public void onGroundObjectSpawned(GroundObjectSpawned event)
    {
        onSpawn(event.getGroundObject());
    }

    @Subscribe
    public void onGroundObjectDespawned(GroundObjectDespawned event)
    {
        onDespawn(event.getGroundObject());
    }

    @Subscribe
    public void onWallObjectSpawned(WallObjectSpawned event)
    {
        onSpawn(event.getWallObject());
    }

    @Subscribe
    public void onWallObjectDespawned(WallObjectDespawned event)
    {
        onDespawn(event.getWallObject());
    }

    @Subscribe
    public void onDecorativeObjectSpawned(DecorativeObjectSpawned event)
    {
        onSpawn(event.getDecorativeObject());
    }

    @Subscribe
    public void onDecorativeObjectDespawned(DecorativeObjectDespawned event)
    {
        onDespawn(event.getDecorativeObject());
    }

    private void onSpawn(TileObject object)
    {
        Activation current = currentClientActivation();
        if (current != null && houseScene.add(current.catalog, object))
        {
            sceneDirty = true;
        }
    }

    private void onDespawn(TileObject object)
    {
        if (currentClientActivation() != null && houseScene.remove(object))
        {
            sceneDirty = true;
        }
    }

    private void refresh(Activation current, boolean settingsRequested)
    {
        if (current == null || activation != current)
        {
            return;
        }
        synchronizeActivation(current);
        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return;
        }
        // Keep unapplied settings dirty if reading the inventory or scene interrupts this refresh.
        Settings requestedSettings = settingsRequested ? new Settings(config) : null;
        optionsDirty |= requestedSettings != null && !requestedSettings.matches(appliedSettings);
        if (scopeDirty)
        {
            String currentScope = slotScope();
            if (!Objects.equals(currentScope, scanScope))
            {
                if (scanScope != null)
                {
                    clearPlan();
                    houseScene.clear();
                    current.highlights = List.of();
                }
                scanScope = currentScope;
                sceneDirty = true;
            }
            scopeDirty = false;
        }
        Map<Integer, Long> counts = null;
        if (inventoryDirty)
        {
            ItemContainer inventory = client.getItemContainer(InventoryID.INV);
            counts = inventory == null ? Map.of() : InventoryMaterials.count(inventory.getItems());
        }

        sceneDirty |= houseScene.synchronize(current.catalog);
        if (viewerWorld != null && (!houseScene.isActive() || viewerWorld != client.getTopLevelWorldView()
            || viewerScene != viewerWorld.getScene()))
        {
            clearPendingViewer();
        }
        ShoppingList.Snapshot plan;
        if (!sceneDirty && !optionsDirty)
        {
            if (counts == null)
            {
                return;
            }
            plan = shoppingList.updateInventory(counts);
        }
        else
        {
            boolean active = houseScene.isActive();
            if (sceneDirty)
            {
                sceneObjects = active ? scanFurniture(current.catalog) : Map.of();
            }
            if (active || optionsDirty)
            {
                Settings settings = requestedSettings == null ? new Settings(config) : requestedSettings;
                plan = updateOptions(current, active, counts, settings);
                appliedSettings = settings;
                optionsDirty = false;
            }
            else
            {
                plan = shoppingList.update(houseScene.generation(), false, List.of(), this::materialName, counts);
                current.highlights = List.of();
            }
            sceneDirty = false;
        }
        inventoryDirty = false;
        publishPlan(current, plan);
    }

    private void clearPlan()
    {
        scanScope = null;
        lastScan = List.of();
        sceneObjects = Map.of();
        evaluatedLevels.clear();
        evaluatedOptions.clear();
        eligibility = null;
        appliedSettings = null;
        shoppingList.clear();
        sceneDirty = true;
        optionsDirty = true;
        scopeDirty = true;
        inventoryDirty = true;
    }

    private Map<String, List<TileObject>> scanFurniture(FurnitureCatalog currentCatalog)
    {
        Map<String, List<TileObject>> objectsBySlot = new HashMap<>();
        List<ScannedPlacement> scan = new ArrayList<>();
        for (HouseScene.FurniturePlacement placement : houseScene.placements(currentCatalog))
        {
            String slotId = scanScope == null || placement.slotId == null ? null : scanScope + placement.slotId;
            ShoppingList.Room room = new ShoppingList.Room(placement.roomId, placement.roomName,
                placement.roomFloor, placement.roomX, placement.roomY);
            scan.add(new ScannedPlacement(placement.id, placement.location, placement.furniture, slotId, room));
            objectsBySlot.put(placement.id, placement.objects);
        }
        lastScan = List.copyOf(scan);
        return objectsBySlot;
    }

    private ShoppingList.Snapshot updateOptions(Activation owner, boolean active, Map<Integer, Long> counts,
        Settings settings)
    {
        if (lastScan.isEmpty())
        {
            ShoppingList.Snapshot plan = shoppingList.update(houseScene.generation(), active, List.of(),
                this::materialName, counts);
            owner.highlights = List.of();
            return plan;
        }
        if (engine == null)
        {
            engine = owner.catalog.readRecipes(client);
        }

        Eligibility current = new Eligibility(client.getRealSkillLevel(Skill.CONSTRUCTION), settings);
        if (!current.matches(eligibility) || evaluatedBoostsChanged())
        {
            evaluatedLevels.clear();
            evaluatedOptions.clear();
            eligibility = current;
        }
        evaluatedLevels.put(Skill.CONSTRUCTION, current.construction);
        boolean showUpgrades = settings.showUpgrades;
        boolean showReplacements = settings.showReplacements;
        boolean showEmpty = settings.showEmptySlots;
        ToIntFunction<Skill> otherLevels = skill -> evaluatedLevels.computeIfAbsent(skill, client::getBoostedSkillLevel);
        List<Highlight> result = new ArrayList<>();
        List<ShoppingList.Placement> plan = new ArrayList<>();
        for (ScannedPlacement placement : lastScan)
        {
            boolean empty = placement.furniture.rowId == 0;
            boolean visible = empty ? showEmpty : showUpgrades || showReplacements;
            List<UpgradeOption> options = List.of();
            if (visible)
            {
                PlacementOptions eligible = evaluatedOptions.computeIfAbsent(placement.furniture, furniture ->
                    new PlacementOptions(engine.options(furniture, current.construction, otherLevels,
                        settings.crystalSaw, settings.stewBoost, true, settings.excludedMaterials, settings.showEventRewards)));
                options = empty || showUpgrades && showReplacements ? eligible.all
                    : showUpgrades ? eligible.upgrades : eligible.replacements;
            }
            List<TileObject> objects = sceneObjects.get(placement.id);
            if (objects != null && !options.isEmpty())
            {
                result.add(new Highlight(objects, options, placement.slotId, empty));
            }
            plan.add(new ShoppingList.Placement(placement.id, placement.furniture.rowId,
                engine.installedTier(placement.furniture), placement.location, options, placement.slotId, placement.room));
        }
        ShoppingList.Snapshot snapshot = shoppingList.update(houseScene.generation(), active, plan, this::materialName, counts);
        owner.highlights = List.copyOf(result);
        return snapshot;
    }

    private boolean evaluatedBoostsChanged()
    {
        for (Map.Entry<Skill, Integer> entry : evaluatedLevels.entrySet())
        {
            Skill skill = entry.getKey();
            if (skill != Skill.CONSTRUCTION && client.getBoostedSkillLevel(skill) != entry.getValue())
            {
                return true;
            }
        }
        return false;
    }

    private String slotScope()
    {
        long accountHash = client.getAccountHash();
        if (accountHash == RuneScapeProfile.ACCOUNT_HASH_INVALID)
        {
            return null;
        }
        return RuneScapeProfileType.getCurrent(client).name() + ":"
            + Long.toUnsignedString(accountHash, 36) + ":";
    }

    private String materialName(int itemId)
    {
        if (itemId == ItemID.ANY_NAILS)
        {
            return "Any nails (minimum)";
        }
        return itemManager.getItemComposition(itemId).getName();
    }

    private ShoppingList.Entry activePlanEntry(Activation current, String slotId)
    {
        ShoppingList.Snapshot snapshot = current.publishedPlan.snapshot;
        if (slotId != null && snapshot.active)
        {
            for (ShoppingList.Entry entry : snapshot.placements)
            {
                if (slotId.equals(entry.slotId))
                {
                    return entry;
                }
            }
        }
        return null;
    }

    private void setPlanInclusionFromMenu(Activation current, ShoppingList.Entry requested, boolean include)
    {
        if (activation != current || clientActivation != current)
        {
            return;
        }
        WorldView view = activeViewerWorld();
        if (view == null)
        {
            return;
        }
        Scene scene = view.getScene();
        int plane = view.getPlane();
        // The sidebar owns previews. The client thread validates and applies the selection.
        SwingUtilities.invokeLater(() ->
        {
            if (activation != current)
            {
                return;
            }
            Integer preview = include ? panel.previewTargetFor(requested.id) : null;
            clientThread.invokeLater(() ->
            {
                if (activation != current || clientActivation != current || activeViewerWorld() != view
                    || view.getScene() != scene || view.getPlane() != plane)
                {
                    return;
                }
                if (sceneDirty || scopeDirty || optionsDirty)
                {
                    refresh(current, false);
                }
                ShoppingList.Entry entry = activePlanEntry(current, requested.slotId);
                if (entry == null || !entry.id.equals(requested.id)
                    || !Objects.equals(entry.selectedTargetRowId, requested.selectedTargetRowId))
                {
                    return;
                }
                Integer target = null;
                if (include)
                {
                    boolean validPreview = preview != null
                        && entry.options.stream().anyMatch(option -> option.targetRowId == preview);
                    target = validPreview ? preview : entry.options.get(0).targetRowId;
                }
                publishPlan(current, shoppingList.select(entry.id, target));
            });
        });
    }

    private void selectShoppingTarget(String placementId, Integer targetRowId, long sequence)
    {
        scheduleSelection(sequence, () -> shoppingList.select(placementId, targetRowId));
    }

    private void selectShoppingTargets(Map<String, Integer> targets, long sequence)
    {
        scheduleSelection(sequence, () -> shoppingList.selectAll(targets));
    }

    private void scheduleSelection(long sequence, Supplier<ShoppingList.Snapshot> apply)
    {
        Activation current = activation;
        if (current != null)
        {
            clientThread.invokeLater(() ->
            {
                if (activation == current && clientActivation == current)
                {
                    // A rejected request can leave the same snapshot and still needs an acknowledgement.
                    publishPlan(current, apply.get(), sequence);
                }
            });
        }
    }

    private void publishPlan(Activation current, ShoppingList.Snapshot plan)
    {
        publishPlan(current, plan, current.publishedPlan.acknowledgedSelection);
    }

    private void publishPlan(Activation current, ShoppingList.Snapshot plan, long acknowledgedSelection)
    {
        PlanPublication previous = current.publishedPlan;
        if (activation != current || (previous.snapshot == plan && previous.acknowledgedSelection == acknowledgedSelection))
        {
            return;
        }
        PlanPublication publication = new PlanPublication(plan, acknowledgedSelection);
        current.publishedPlan = publication;
        SwingUtilities.invokeLater(() ->
        {
            if (activation == current && current.publishedPlan == publication)
            {
                panel.update(publication.snapshot, publication.acknowledgedSelection);
            }
        });
    }

    private static final class Activation
    {
        private final FurnitureCatalog catalog;
        private final AtomicBoolean settingsQueued = new AtomicBoolean();
        private final AtomicBoolean filtersQueued = new AtomicBoolean();
        private volatile PlanPublication publishedPlan = new PlanPublication(ShoppingList.Snapshot.EMPTY, 0L);
        private volatile List<Highlight> highlights = List.of();

        private Activation(FurnitureCatalog catalog)
        {
            this.catalog = catalog;
        }
    }

    private static final class PlanPublication
    {
        private final ShoppingList.Snapshot snapshot;
        private final long acknowledgedSelection;

        private PlanPublication(ShoppingList.Snapshot snapshot, long acknowledgedSelection)
        {
            this.snapshot = snapshot;
            this.acknowledgedSelection = acknowledgedSelection;
        }
    }

    List<Highlight> getHighlights()
    {
        Activation current = activation;
        return current == null ? List.of() : current.highlights;
    }

    private static final class PlacementOptions
    {
        final List<UpgradeOption> all;
        final List<UpgradeOption> upgrades;
        final List<UpgradeOption> replacements;

        private PlacementOptions(List<UpgradeOption> all)
        {
            this.all = all;
            // The engine returns direct routes before replacements.
            int split = all.size();
            while (split > 0 && all.get(split - 1).replacement)
            {
                split--;
            }
            upgrades = split == all.size() ? all : split == 0 ? List.of() : List.copyOf(all.subList(0, split));
            replacements = split == 0 ? all : split == all.size() ? List.of() : List.copyOf(all.subList(split, all.size()));
        }
    }

    private static final class Eligibility
    {
        final int construction;
        private final Settings settings;

        private Eligibility(int construction, Settings settings)
        {
            this.construction = construction;
            this.settings = settings;
        }

        private boolean matches(Eligibility other)
        {
            return other != null && construction == other.construction && settings.sameEligibility(other.settings);
        }
    }

    private static final class Settings
    {
        final boolean showUpgrades;
        final boolean showReplacements;
        final boolean showEmptySlots;
        final boolean crystalSaw;
        final int stewBoost;
        final boolean showEventRewards;
        final Set<Integer> excludedMaterials;

        private Settings(HouseUpgradesConfig config)
        {
            showUpgrades = config.showUpgrades();
            showReplacements = config.showReplacements();
            showEmptySlots = config.showEmptyHotspots();
            crystalSaw = config.crystalSaw();
            stewBoost = config.stewBoost();
            showEventRewards = config.showEventRewards();
            Set<Integer> excluded = new HashSet<>();
            if (!config.includeGoldLeaf())
            {
                excluded.add(ItemID.GOLD_LEAF);
            }
            if (!config.includeMarbleBlock())
            {
                excluded.add(ItemID.MARBLE_BLOCK);
            }
            if (!config.includeCondensedGold())
            {
                excluded.add(ItemID.POH_CONDENSED_GOLD);
            }
            if (!config.includeMagicStone())
            {
                excluded.add(ItemID.POH_MAGIC_CRYSTAL);
            }
            excludedMaterials = Set.copyOf(excluded);
        }

        private boolean matches(Settings other)
        {
            return other != null && showUpgrades == other.showUpgrades && showReplacements == other.showReplacements
                && showEmptySlots == other.showEmptySlots && sameEligibility(other);
        }

        private boolean sameEligibility(Settings other)
        {
            return crystalSaw == other.crystalSaw && stewBoost == other.stewBoost
                && showEventRewards == other.showEventRewards && excludedMaterials.equals(other.excludedMaterials);
        }
    }

    private static final class ScannedPlacement
    {
        final String id;
        final String location;
        final FurnitureCatalog.Placement furniture;
        final String slotId;
        final ShoppingList.Room room;

        private ScannedPlacement(String id, String location, FurnitureCatalog.Placement furniture, String slotId,
            ShoppingList.Room room)
        {
            this.id = id;
            this.location = location;
            this.furniture = furniture;
            this.slotId = slotId;
            this.room = room;
        }
    }

    static final class Highlight
    {
        final List<TileObject> objects;
        final List<UpgradeOption> options;
        final boolean hasUpgrade;
        final boolean empty;
        final String slotId;

        private Highlight(List<TileObject> objects, List<UpgradeOption> options, String slotId, boolean empty)
        {
            this.objects = List.copyOf(objects);
            this.options = List.copyOf(options);
            boolean hasDirectUpgrade = false;
            for (UpgradeOption option : options)
            {
                if (!option.replacement)
                {
                    hasDirectUpgrade = true;
                    break;
                }
            }
            this.hasUpgrade = hasDirectUpgrade;
            this.slotId = slotId;
            this.empty = empty;
        }
    }
}
