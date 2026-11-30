package com.houseupgrades;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    private List<ScannedPlacement> lastScan = List.of();
    private Map<String, List<TileObject>> sceneObjects = Map.of();
    private String scanScope;
    private NavigationButton navigation;
    private volatile PlanPublication publishedPlan;
    private volatile FurnitureCatalog catalog;
    private UpgradeEngine engine;
    private WorldView viewerWorld;
    private Scene viewerScene;
    private Object[] viewerCompletion;
    // Client events and queued refreshes own these flags on the game thread.
    private boolean sceneDirty = true;
    private boolean optionsDirty = true;
    private boolean scopeDirty = true;
    private boolean inventoryDirty = true;
    private volatile List<Highlight> highlights = List.of();

    @Provides
    HouseUpgradesConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(HouseUpgradesConfig.class);
    }

    @Override
    protected void startUp() throws Exception
    {
        catalog = FurnitureCatalog.load();
        overlayManager.add(overlay);
        ShoppingList.Snapshot emptyPlan = ShoppingList.Snapshot.EMPTY;
        publishedPlan = new PlanPublication(emptyPlan, 0L);
        panel.setSelectionListener(this::selectShoppingTarget);
        panel.setBatchSelectionListener(this::selectShoppingTargets);
        panel.setExclusionListener(this::excludeFromSidebar);
        panel.setFilterListener(this::setDisplayFilter);
        updateFilterControls();
        panel.update(emptyPlan, 0L);
        navigation = NavigationButton.builder()
            .tooltip("House Upgrades")
            .icon(skillIcons.getSkillImage(Skill.CONSTRUCTION))
            .priority(7)
            .panel(panel)
            .build();
        clientToolbar.addNavigation(navigation);
        clientThread.invokeLater(this::refresh);
    }

    @Override
    protected void shutDown()
    {
        overlayManager.remove(overlay);
        catalog = null;
        highlights = List.of();
        if (navigation != null)
        {
            clientToolbar.removeNavigation(navigation);
            navigation = null;
        }
        clientThread.invoke(() ->
        {
            clearPendingViewer();
            houseScene.clear();
            engine = null;
            clearPlan();
        });
    }

    @Subscribe
    public void onGameTick(GameTick event)
    {
        refresh();
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        GameState state = event.getGameState();
        inventoryDirty = true;
        if (state != GameState.LOGGED_IN)
        {
            clearPendingViewer();
            houseScene.clear();
            sceneObjects = Map.of();
            highlights = List.of();
            if (state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR)
            {
                clearPlan();
            }
            publishPlan(catalog, shoppingList.update(houseScene.generation(), false, List.of(), this::materialName));
        }
        scopeDirty = true;
        optionsDirty = true;
    }

    @Subscribe
    public void onItemContainerChanged(ItemContainerChanged event)
    {
        if (event.getContainerId() == InventoryID.INV)
        {
            inventoryDirty = true;
        }
    }

    @Subscribe
    public void onVarbitChanged(VarbitChanged event)
    {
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
        invalidateHouseViewer();
        scopeDirty = true;
    }

    @Subscribe
    public void onWorldChanged(WorldChanged event)
    {
        invalidateHouseViewer();
        scopeDirty = true;
    }

    @Subscribe
    public void onScriptPreFired(ScriptPreFired event)
    {
        int script = event.getScriptId();
        if (catalog == null || (script != HouseViewerSnapshot.SET_ROOM_SCRIPT
            && script != HouseViewerSnapshot.INITIALIZE_SCRIPT))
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
        if (event.getScriptId() != HouseViewerSnapshot.INITIALIZE_SCRIPT || viewerCompletion == null)
        {
            return;
        }
        try
        {
            FurnitureCatalog currentCatalog = catalog;
            if (currentCatalog == null || viewerWorld == null || viewerWorld != activeViewerWorld()
                || viewerScene != viewerWorld.getScene())
            {
                return;
            }
            Widget map = client.getWidget(InterfaceID.PohViewer.MAP);
            if (map == null || map.isHidden())
            {
                return;
            }
            sceneDirty |= houseScene.synchronize(currentCatalog);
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
        if (event.getGroupId() == InterfaceID.POH_VIEWER)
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
            scheduleRefresh();
        }
    }

    @Subscribe
    public void onProfileChanged(ProfileChanged event)
    {
        scheduleRefresh();
    }

    @Subscribe
    public void onMenuOpened(MenuOpened event)
    {
        if (houseScene.isActive())
        {
            menu.onMenuOpened(event, highlights, this::excludeFromMenu, this::activePlanEntry,
                this::setPlanInclusionFromMenu);
        }
    }

    private void scheduleRefresh()
    {
        FurnitureCatalog currentCatalog = catalog;
        SwingUtilities.invokeLater(() ->
        {
            if (currentCatalog != null && catalog == currentCatalog)
            {
                updateFilterControls();
            }
        });
        clientThread.invokeLater(() ->
        {
            optionsDirty = true;
            refresh();
        });
    }

    private void setDisplayFilter(String key, boolean enabled)
    {
        if (catalog != null)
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
        FurnitureCatalog currentCatalog = catalog;
        if (currentCatalog != null && houseScene.add(currentCatalog, object))
        {
            sceneDirty = true;
        }
    }

    private void onDespawn(TileObject object)
    {
        if (houseScene.remove(object))
        {
            sceneDirty = true;
        }
    }

    private void refresh()
    {
        FurnitureCatalog currentCatalog = catalog;
        if (currentCatalog == null)
        {
            return;
        }
        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return;
        }
        if (scopeDirty)
        {
            String currentScope = slotScope();
            if (!Objects.equals(currentScope, scanScope))
            {
                if (scanScope != null)
                {
                    clearPlan();
                    houseScene.clear();
                    highlights = List.of();
                }
                scanScope = currentScope;
                sceneDirty = true;
            }
            scopeDirty = false;
        }
        ShoppingList.Snapshot inventoryPlan = null;
        if (inventoryDirty)
        {
            inventoryDirty = false;
            ItemContainer inventory = client.getItemContainer(InventoryID.INV);
            Map<Integer, Long> counts = inventory == null ? Map.of() : InventoryMaterials.count(inventory.getItems());
            inventoryPlan = shoppingList.updateInventory(counts);
        }

        boolean scanChanged = houseScene.synchronize(currentCatalog) || sceneDirty;
        if (viewerWorld != null && (!houseScene.isActive() || viewerWorld != client.getTopLevelWorldView()
            || viewerScene != viewerWorld.getScene()))
        {
            clearPendingViewer();
        }
        if (!scanChanged && !optionsDirty)
        {
            if (inventoryPlan != null)
            {
                publishPlan(currentCatalog, inventoryPlan);
            }
            return;
        }
        sceneDirty = false;
        boolean active = houseScene.isActive();
        if (scanChanged)
        {
            sceneObjects = active ? scanFurniture(currentCatalog) : Map.of();
        }
        if (active || optionsDirty)
        {
            optionsDirty = false;
            updateOptions(currentCatalog, active);
        }
        else
        {
            highlights = List.of();
            publishPlan(currentCatalog,
                shoppingList.update(houseScene.generation(), false, List.of(), this::materialName));
        }
    }

    private void clearPlan()
    {
        scanScope = null;
        lastScan = List.of();
        sceneObjects = Map.of();
        evaluatedLevels.clear();
        evaluatedOptions.clear();
        eligibility = null;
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
            String slotId = scanScope == null || placement.exclusionId == null
                ? null : scanScope + placement.exclusionId;
            Set<String> legacySlotIds = scanScope == null || placement.legacyExclusionIds.isEmpty()
                ? Set.of() : placement.legacyExclusionIds.stream()
                    .map(id -> scanScope + id).collect(Collectors.toUnmodifiableSet());
            ShoppingList.Room room = new ShoppingList.Room(placement.roomId, placement.roomName,
                placement.roomFloor, placement.roomX, placement.roomY);
            scan.add(new ScannedPlacement(placement.id, placement.location, placement.furniture, slotId,
                legacySlotIds, room));
            objectsBySlot.put(placement.id, placement.objects);
        }
        lastScan = List.copyOf(scan);
        return objectsBySlot;
    }

    private void updateOptions(FurnitureCatalog currentCatalog, boolean active)
    {
        if (lastScan.isEmpty())
        {
            highlights = List.of();
            publishPlan(currentCatalog,
                shoppingList.update(houseScene.generation(), active, List.of(), this::materialName));
            return;
        }
        if (engine == null)
        {
            engine = currentCatalog.readRecipes(client);
        }

        Eligibility current = new Eligibility(client.getRealSkillLevel(Skill.CONSTRUCTION), config);
        if (!current.matches(eligibility) || evaluatedBoostsChanged())
        {
            evaluatedLevels.clear();
            evaluatedOptions.clear();
            eligibility = current;
        }
        evaluatedLevels.put(Skill.CONSTRUCTION, current.construction);
        boolean showUpgrades = config.showUpgrades();
        boolean showReplacements = config.showReplacements();
        boolean showEmpty = config.showEmptyHotspots();
        Set<String> excludedSlots = SlotExclusions.read(config.excludedSlots());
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
                        current.crystalSaw, current.stewBoost, true, current.excludedMaterials, current.showEventRewards)));
                options = empty || showUpgrades && showReplacements ? eligible.all
                    : showUpgrades ? eligible.upgrades : eligible.replacements;
            }
            List<TileObject> objects = sceneObjects.get(placement.id);
            boolean excluded = !excludedSlots.isEmpty() && (excludedSlots.contains(placement.slotId)
                || !Collections.disjoint(excludedSlots, placement.legacySlotIds));
            if (objects != null && !options.isEmpty() && !excluded)
            {
                String label = SlotExclusions.label(options.get(0).currentName, placement.location);
                result.add(new Highlight(objects, options, placement.slotId, label, empty));
            }
            plan.add(new ShoppingList.Placement(placement.id, placement.furniture.rowId,
                engine.installedTier(placement.furniture), placement.location, options, placement.slotId, excluded,
                placement.room));
        }
        if (catalog == currentCatalog)
        {
            highlights = List.copyOf(result);
            publishPlan(currentCatalog,
                shoppingList.update(houseScene.generation(), active, plan, this::materialName));
        }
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

    private void excludeFromMenu(String slotId, String label)
    {
        if (slotId != null && highlights.stream().anyMatch(highlight -> slotId.equals(highlight.slotId)))
        {
            excludeSlot(slotId, label);
        }
    }

    private void excludeFromSidebar(ShoppingList.Entry entry)
    {
        if (entry.slotId == null)
        {
            return;
        }
        clientThread.invokeLater(() ->
        {
            PlanPublication current = publishedPlan;
            if (catalog != null && current != null
                && current.snapshot.placements.stream().anyMatch(row -> row.id.equals(entry.id)
                    && Objects.equals(row.slotId, entry.slotId)))
            {
                excludeSlot(entry.slotId, SlotExclusions.label(entry.title, entry.location));
            }
        });
    }

    private void excludeSlot(String slotId, String label)
    {
        if (catalog == null)
        {
            return;
        }
        String previous = config.excludedSlots();
        String updated = SlotExclusions.add(previous, slotId, label);
        if (!Objects.equals(previous, updated))
        {
            configManager.setConfiguration(HouseUpgradesConfig.GROUP, HouseUpgradesConfig.EXCLUDED_SLOTS, updated);
        }
    }

    private String materialName(int itemId)
    {
        if (itemId == ItemID.ANY_NAILS)
        {
            return "Any nails (minimum)";
        }
        return itemManager.getItemComposition(itemId).getName();
    }

    private ShoppingList.Entry activePlanEntry(String slotId)
    {
        PlanPublication current = publishedPlan;
        if (slotId != null && current != null && current.snapshot.active)
        {
            for (ShoppingList.Entry entry : current.snapshot.placements)
            {
                if (slotId.equals(entry.slotId))
                {
                    return entry;
                }
            }
        }
        return null;
    }

    private void setPlanInclusionFromMenu(ShoppingList.Entry requested, boolean include)
    {
        FurnitureCatalog currentCatalog = catalog;
        WorldView view = activeViewerWorld();
        if (currentCatalog == null || view == null)
        {
            return;
        }
        Scene scene = view.getScene();
        int plane = view.getPlane();
        // The sidebar owns previews. The client thread validates and applies the selection.
        SwingUtilities.invokeLater(() ->
        {
            Integer preview = include ? panel.previewTargetFor(requested.id) : null;
            clientThread.invokeLater(() ->
            {
                if (catalog != currentCatalog || activeViewerWorld() != view
                    || view.getScene() != scene || view.getPlane() != plane)
                {
                    return;
                }
                if (sceneDirty || scopeDirty || optionsDirty)
                {
                    refresh();
                }
                ShoppingList.Entry entry = activePlanEntry(requested.slotId);
                if (entry == null || entry.excluded || !entry.id.equals(requested.id)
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
                publishPlan(currentCatalog, shoppingList.select(entry.id, target));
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
        FurnitureCatalog currentCatalog = catalog;
        if (currentCatalog != null)
        {
            clientThread.invokeLater(() ->
            {
                if (catalog == currentCatalog)
                {
                    // A rejected request can leave the same snapshot and still needs an acknowledgement.
                    publishPlan(currentCatalog, apply.get(), sequence);
                }
            });
        }
    }

    private void publishPlan(FurnitureCatalog currentCatalog, ShoppingList.Snapshot plan)
    {
        PlanPublication current = publishedPlan;
        publishPlan(currentCatalog, plan, current == null ? 0L : current.acknowledgedSelection);
    }

    private void publishPlan(FurnitureCatalog currentCatalog, ShoppingList.Snapshot plan, long acknowledgedSelection)
    {
        PlanPublication current = publishedPlan;
        if (currentCatalog == null || catalog != currentCatalog
            || (current != null && current.snapshot == plan && current.acknowledgedSelection == acknowledgedSelection))
        {
            return;
        }
        PlanPublication publication = new PlanPublication(plan, acknowledgedSelection);
        publishedPlan = publication;
        SwingUtilities.invokeLater(() ->
        {
            if (catalog == currentCatalog && publishedPlan == publication)
            {
                panel.update(publication.snapshot, publication.acknowledgedSelection);
            }
        });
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
        return highlights;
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
        final boolean crystalSaw;
        final int stewBoost;
        final boolean showEventRewards;
        final Set<Integer> excludedMaterials = new HashSet<>();

        private Eligibility(int construction, HouseUpgradesConfig config)
        {
            this.construction = construction;
            crystalSaw = config.crystalSaw();
            stewBoost = config.stewBoost();
            showEventRewards = config.showEventRewards();
            if (!config.includeGoldLeaf())
            {
                excludedMaterials.add(ItemID.GOLD_LEAF);
            }
            if (!config.includeMarbleBlock())
            {
                excludedMaterials.add(ItemID.MARBLE_BLOCK);
            }
            if (!config.includeCondensedGold())
            {
                excludedMaterials.add(ItemID.POH_CONDENSED_GOLD);
            }
            if (!config.includeMagicStone())
            {
                excludedMaterials.add(ItemID.POH_MAGIC_CRYSTAL);
            }
        }

        private boolean matches(Eligibility other)
        {
            return other != null && construction == other.construction && crystalSaw == other.crystalSaw
                && stewBoost == other.stewBoost
                && showEventRewards == other.showEventRewards && excludedMaterials.equals(other.excludedMaterials);
        }
    }

    private static final class ScannedPlacement
    {
        final String id;
        final String location;
        final FurnitureCatalog.Placement furniture;
        final String slotId;
        final Set<String> legacySlotIds;
        final ShoppingList.Room room;

        private ScannedPlacement(String id, String location, FurnitureCatalog.Placement furniture, String slotId,
            Set<String> legacySlotIds, ShoppingList.Room room)
        {
            this.id = id;
            this.location = location;
            this.furniture = furniture;
            this.slotId = slotId;
            this.legacySlotIds = legacySlotIds;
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
        final String label;

        private Highlight(List<TileObject> objects, List<UpgradeOption> options, String slotId, String label,
            boolean empty)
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
            this.label = label;
            this.empty = empty;
        }
    }
}
