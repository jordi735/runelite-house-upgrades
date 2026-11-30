package com.houseupgrades;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UpgradeEngineTest
{
    private static final ToIntFunction<Skill> NO_OTHER_LEVELS = skill -> 0;

    @Test
    public void poolRequiresBothBoostsAtLevel82()
    {
        int hotspot = 1;
        int rejuvenation = 10;
        int fancy = 11;
        int ornate = 12;
        Map<Integer, Integer> ornateMaterials = Map.of(
            ItemID.GOLD_LEAF, 5, ItemID.ANTIVENOM4, 10, ItemID.BLOODRUNE, 1000);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(rejuvenation, fancy, ornate)), List.of(
            recipe(rejuvenation, "Rejuvenation pool", 80, Map.of(), 1, List.of(), false),
            recipe(fancy, "Fancy rejuvenation pool", 85, Map.of(ItemID._4DOSE2RESTORE, 10, ItemID.MARBLE_BLOCK, 2),
                1, List.of(), false),
            recipe(ornate, "Ornate rejuvenation pool", 90, ornateMaterials, 1, List.of(), false)),
            List.of(rule(hotspot, rejuvenation, "pool", true, false), rule(hotspot, fancy, "pool", true, false),
                rule(hotspot, ornate, "pool", true, false)));
        FurnitureCatalog.Placement placement = placement(hotspot, fancy, false);

        assertTrue(engine.options(placement, 82, NO_OTHER_LEVELS, false, 5, false, Set.of(), false).isEmpty());
        assertTrue(engine.options(placement, 82, NO_OTHER_LEVELS, true, 4, false, Set.of(), false).isEmpty());

        List<UpgradeOption> options = engine.options(placement, 82, NO_OTHER_LEVELS, true, 5, false, Set.of(), false);
        assertEquals(1, options.size());
        UpgradeOption option = options.get(0);
        assertEquals("Fancy rejuvenation pool", option.currentName);
        assertEquals("Ornate rejuvenation pool", option.targetName);
        assertEquals(90, option.requiredConstruction);
        assertEquals(ornate, option.targetRowId);
        assertEquals(ornateMaterials, option.materials);
        assertFalse(option.replacement);
    }

    @Test
    public void jewelleryBoxMustUpgradeOneTierAtATime()
    {
        int hotspot = 2;
        int basic = 20;
        int fancy = 21;
        int ornate = 22;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(basic, fancy, ornate)), List.of(
            recipe(basic, "Basic jewellery box", 81, Map.of(), -1, List.of(), false),
            recipe(fancy, "Fancy jewellery box", 86, Map.of(ItemID.GOLD_LEAF, 1), 1, List.of(), false),
            recipe(ornate, "Ornate jewellery box", 91, Map.of(ItemID.GOLD_LEAF, 2), 1, List.of(), false)),
            List.of(rule(hotspot, basic, "jewellery box", true, true),
                rule(hotspot, fancy, "jewellery box", true, true), rule(hotspot, ornate, "jewellery box", true, true)));

        List<UpgradeOption> fromBasic = engine.options(placement(hotspot, basic, false), 99,
            NO_OTHER_LEVELS, false, 0, true, Set.of(), false);
        assertEquals(Set.of(fancy, ornate), targetRows(fromBasic));
        UpgradeOption plan = target(fromBasic, ornate);
        assertEquals(List.of(fancy, ornate), stepRows(plan));
        assertEquals(Map.of(ItemID.GOLD_LEAF, 3), plan.materials);
        assertFalse(plan.steps.get(0).build);
        assertFalse(plan.replacement);
        assertEquals(Set.of(ornate), targetRows(engine.options(placement(hotspot, fancy, false), 99,
            NO_OTHER_LEVELS, false, 0, true, Set.of(), false)));
        assertTrue(engine.options(placement(hotspot, ornate, false), 99,
            NO_OTHER_LEVELS, false, 0, true, Set.of(), false).isEmpty());
    }

    @Test
    public void emptySlotKeepsTheFullRequiredChainAndAllowsAnIndependentBuild()
    {
        int hotspot = 23;
        int basic = 101;
        int middle = 102;
        int last = 103;
        int independent = 104;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(basic, middle, last, independent)), List.of(
            recipe(basic, "Basic", 40, Map.of(ItemID.PLANK_OAK, 5), 1, List.of(), false),
            recipe(middle, "Intermediate", 50, Map.of(ItemID.PLANK_OAK, 3, ItemID.GOLD_LEAF, 2), 1, List.of(), false),
            recipe(last, "Final", 60, Map.of(ItemID.PLANK_OAK, 4), 1, List.of(), false),
            recipe(independent, "Separate build", 65, Map.of(ItemID.PLANK_MAHOGANY, 6), -1, List.of(), false)),
            List.of(rule(hotspot, basic, "line", true, false), rule(hotspot, middle, "line", true, false),
                rule(hotspot, last, "line", true, false), rule(hotspot, independent, "line", true, true)));
        FurnitureCatalog.Placement empty =
            new FurnitureCatalog.Placement(hotspot, 0, false, false, 0, "Furniture space");

        List<UpgradeOption> choices = engine.options(empty, 65, NO_OTHER_LEVELS, false, 0, false, Set.of(), false);
        UpgradeOption plan = target(choices, last);
        assertTrue(plan.empty);
        assertEquals(List.of(basic, middle, last), stepRows(plan));
        assertTrue(plan.steps.get(0).build);
        assertFalse(plan.steps.get(2).build);
        assertEquals(Map.of(ItemID.PLANK_OAK, 12, ItemID.GOLD_LEAF, 2), plan.materials);
        assertEquals(List.of(independent), stepRows(target(choices, independent)));
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 6), target(choices, independent).materials);

        assertEquals(Set.of(basic, independent), targetRows(engine.options(empty, 65, NO_OTHER_LEVELS,
            false, 0, false, Set.of(ItemID.GOLD_LEAF), false)));
        UpgradeOption fromMiddle = target(engine.options(placement(hotspot, middle, false), 60,
            NO_OTHER_LEVELS, false, 0, false, Set.of(ItemID.GOLD_LEAF), false), last);
        assertEquals(List.of(last), stepRows(fromMiddle));
        assertEquals(Map.of(ItemID.PLANK_OAK, 4), fromMiddle.materials);
    }

    @Test
    public void removingAnOlderPieceCanLeadToAReplacementChain()
    {
        int hotspot = 24;
        int old = 120;
        int base = 121;
        int targetRow = 122;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(old, base, targetRow)), List.of(
            recipe(old, "Old furniture", 40, Map.of(ItemID.GOLD_LEAF, 10), -1, List.of(), false),
            recipe(base, "New base", 35, Map.of(ItemID.PLANK_OAK, 5), -1, List.of(), false),
            recipe(targetRow, "New final tier", 55, Map.of(ItemID.PLANK_OAK, 3), 1, List.of(), false)),
            List.of(rule(hotspot, old, "line", true, true), rule(hotspot, base, "line", true, true),
                rule(hotspot, targetRow, "line", true, false)));

        assertTrue(engine.options(placement(hotspot, old, false), 60, NO_OTHER_LEVELS, false, 0,
            false, Set.of(), false).isEmpty());
        UpgradeOption plan = target(engine.options(placement(hotspot, old, false), 60, NO_OTHER_LEVELS, false, 0,
            true, Set.of(ItemID.GOLD_LEAF), false), targetRow);
        assertTrue(plan.replacement);
        assertTrue(plan.steps.get(0).build);
        assertEquals(List.of(base, targetRow), stepRows(plan));
        assertEquals(Map.of(ItemID.PLANK_OAK, 8), plan.materials);
    }

    private static UpgradeOption target(List<UpgradeOption> options, int target)
    {
        return options.stream().filter(option -> option.targetRowId == target).findFirst().orElseThrow();
    }

    private static List<Integer> stepRows(UpgradeOption option)
    {
        return option.steps.stream().map(step -> step.installedRowId).collect(Collectors.toList());
    }

    @Test
    public void hiddenAltarUpgradeUsesMaterialsForTheInstalledSource()
    {
        int hotspot = 3;
        int ancient = 30;
        int lunar = 31;
        int dark = 32;
        int fromAncient = 33;
        int fromLunar = 34;
        int fromDark = 35;
        Map<Integer, Integer> ancientMaterials = Map.of(ItemID.POH_LUNAR_SIGNET, 1, ItemID.ASTRALRUNE, 10_000,
            ItemID.POH_ARCEUUS_SIGNET, 1, ItemID.BLOODRUNE, 5_000, ItemID.SOULRUNE, 5_000);
        Map<Integer, Integer> lunarMaterials = Map.of(ItemID.POH_ANCIENT_SIGNET, 1, ItemID.PHARAOHS_SCEPTRE, 1,
            ItemID.POH_ARCEUUS_SIGNET, 1, ItemID.BLOODRUNE, 5_000, ItemID.SOULRUNE, 5_000);
        Map<Integer, Integer> darkMaterials = Map.of(ItemID.POH_ANCIENT_SIGNET, 1, ItemID.PHARAOHS_SCEPTRE, 1,
            ItemID.POH_LUNAR_SIGNET, 1, ItemID.ASTRALRUNE, 10_000);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(ancient, lunar, dark)), List.of(
            recipe(ancient, "Ancient altar", 80, Map.of(), -1, List.of(), false),
            recipe(lunar, "Lunar altar", 80, Map.of(), -1, List.of(), false),
            recipe(dark, "Dark altar", 80, Map.of(), -1, List.of(), false),
            recipe(fromAncient, "Occult altar", 90, ancientMaterials, -1, List.of(1), true),
            recipe(fromLunar, "Occult altar", 90, lunarMaterials, -1, List.of(2), true),
            recipe(fromDark, "Occult altar", 90, darkMaterials, -1, List.of(3), true)),
            List.of(rule(hotspot, ancient, "altar", true, false), rule(hotspot, lunar, "altar", true, false),
                rule(hotspot, dark, "altar", true, false), rule(hotspot, fromAncient, "altar", true, true),
                new FurnitureCatalog.Rule(hotspot, fromLunar, "altar", true, true, false, fromAncient),
                new FurnitureCatalog.Rule(hotspot, fromDark, "altar", true, true, false, fromAncient)));

        List<UpgradeOption> ancientOptions = engine.options(placement(hotspot, ancient, false), 90,
            NO_OTHER_LEVELS, false, 0, false, Set.of(), false);
        assertEquals(1, ancientOptions.size());
        assertEquals(fromAncient, ancientOptions.get(0).targetRowId);
        assertEquals(ancientMaterials, ancientOptions.get(0).materials);

        List<UpgradeOption> lunarOptions = engine.options(placement(hotspot, lunar, false), 90,
            NO_OTHER_LEVELS, false, 0, false, Set.of(), false);
        assertEquals(1, lunarOptions.size());
        assertEquals(fromLunar, lunarOptions.get(0).targetRowId);
        assertEquals(lunarMaterials, lunarOptions.get(0).materials);
        List<UpgradeOption> darkOptions = engine.options(placement(hotspot, dark, false), 90, NO_OTHER_LEVELS, false, 0,
            true, Set.of(), false);
        assertEquals(1, darkOptions.size());
        assertEquals(fromDark, darkOptions.get(0).targetRowId);
        assertEquals(darkMaterials, darkOptions.get(0).materials);
        assertFalse(darkOptions.get(0).replacement);
    }

    @Test
    public void mountedBasiliskKeepsItsTrophyThroughBothPlaqueUpgrades()
    {
        int hotspot = 6063;
        int teak = 5666;
        int mahogany = 5667;
        int gilded = 5668;
        List<Integer> hotspotRows = List.of(5660, 5663, teak, 5669, 5671, 5673, 5674, 5675, 5676,
            5661, 5664, mahogany, 5662, 5665, gilded, 5670, 5672, 5655, 5656, 5658);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, hotspotRows),
            List.of(recipe(teak, "Basilisk head", 38, Map.of(), -1, List.of(), true),
                recipe(mahogany, "Basilisk head", 58, Map.of(ItemID.PLANK_MAHOGANY, 2), -1, List.of(3), true),
                recipe(gilded, "Basilisk head", 78, Map.of(ItemID.GOLD_LEAF, 2), -1, List.of(15), true)),
            List.of(rule(hotspot, teak, "trophy-basilisk", true, false),
                rule(hotspot, mahogany, "trophy-basilisk", true, false),
                rule(hotspot, gilded, "trophy-basilisk", true, false)));
        List<UpgradeOption> options = engine.options(placement(hotspot, teak, false), 78, NO_OTHER_LEVELS,
            false, 0, false, Set.of(), false);
        assertEquals(Set.of(mahogany, gilded), targetRows(options));
        UpgradeOption plan = target(options, gilded);
        assertFalse(plan.replacement);
        assertEquals(List.of(mahogany, gilded), stepRows(plan));
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 2, ItemID.GOLD_LEAF, 2), plan.materials);
        assertEquals(Set.of(mahogany), targetRows(engine.options(placement(hotspot, teak, false), 78,
            NO_OTHER_LEVELS, false, 0, false, Set.of(ItemID.GOLD_LEAF), false)));
    }

    @Test
    public void swordfishPlaqueUpgradesFromSwordfishWithoutReplacingHarpoonfish()
    {
        int hotspot = 6064;
        int teakSwordfish = 5685;
        int mahoganySwordfish = 5686;
        int teakHarpoonfish = 5688;
        int mahoganyHarpoonfish = 5689;
        List<Integer> hotspotRows = List.of(5682, teakSwordfish, 5687, teakHarpoonfish, 5677, 5678, 5680,
            5683, 5684, mahoganySwordfish, mahoganyHarpoonfish);
        Map<Integer, Integer> materials = Map.of(ItemID.PLANK_MAHOGANY, 2);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, hotspotRows),
            List.of(recipe(teakSwordfish, "Mounted Swordfish", 56, Map.of(), -1, List.of(), true),
                recipe(mahoganySwordfish, "Mounted Swordfish", 76, materials, -1, List.of(4), true),
                recipe(teakHarpoonfish, "Mounted Harpoonfish", 66, Map.of(), -1, List.of(), true),
                recipe(mahoganyHarpoonfish, "Mounted Harpoonfish", 76, materials, -1, List.of(4), true)),
            List.of(rule(hotspot, teakSwordfish, "trophy-swordfish", true, false),
                rule(hotspot, mahoganySwordfish, "trophy-swordfish", true, false),
                rule(hotspot, teakHarpoonfish, "trophy-harpoonfish", true, false),
                rule(hotspot, mahoganyHarpoonfish, "trophy-harpoonfish", true, false)));
        List<UpgradeOption> swordfish = engine.options(placement(hotspot, teakSwordfish, false), 76,
            NO_OTHER_LEVELS, false, 0, false, Set.of(), false);
        assertEquals(Set.of(mahoganySwordfish), targetRows(swordfish));
        assertEquals(materials, swordfish.get(0).materials);
        assertEquals(Set.of(mahoganyHarpoonfish), targetRows(engine.options(placement(hotspot, teakHarpoonfish, false),
            76, NO_OTHER_LEVELS, false, 0, true, Set.of(), false)));
    }

    @Test
    public void naturalTeleportRequiresItsOtherSkillAndDoesNotUseTheSawBoost()
    {
        int hotspot = 4;
        int spiritTree = 40;
        int spiritTreeAndFairyRing = 41;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(spiritTree, spiritTreeAndFairyRing)), List.of(
            recipe(spiritTree, "Spirit tree", 75, Map.of(), -1, List.of(), false),
            new UpgradeEngine.Recipe(spiritTreeAndFairyRing, "Spirit tree & fairy ring",
                Map.of(Skill.CONSTRUCTION, 95, Skill.FARMING, 83), Map.of(ItemID.PLANTPOT_SPIRIT_TREE_SAPLING, 1,
                    ItemID.BITTERCAP_MUSHROOM, 10, ItemID.POH_FAIRY_ENCHANTMENT, 1), -1, List.of(), false)),
            List.of(rule(hotspot, spiritTree, "natural teleport", false, true),
                rule(hotspot, spiritTreeAndFairyRing, "natural teleport", false, true)));
        FurnitureCatalog.Placement placement = placement(hotspot, spiritTree, false);
        ToIntFunction<Skill> farming83 = skill -> skill == Skill.FARMING ? 83 : 0;
        ToIntFunction<Skill> farming82 = skill -> skill == Skill.FARMING ? 82 : 0;

        assertTrue(engine.options(placement, 89, farming83, true, 5, true, Set.of(), false).isEmpty());
        assertTrue(engine.options(placement, 90, farming82, true, 5, true, Set.of(), false).isEmpty());
        assertEquals(Set.of(spiritTreeAndFairyRing),
            targetRows(engine.options(placement, 90, farming83, false, 5, true, Set.of(), false)));
    }

    @Test
    public void replacementsAreOptionalAndRemainWithinTheSameProgression()
    {
        int hotspot = 5;
        int oak = 50;
        int teak = 51;
        int cosmetic = 52;
        int hidden = 53;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(oak, teak, cosmetic, hidden)), List.of(
            recipe(oak, "Oak dining table", 22, Map.of(ItemID.PLANK_OAK, 4), -1, List.of(), false),
            recipe(teak, "Teak table", 38, Map.of(ItemID.PLANK_TEAK, 4), -1, List.of(), false),
            recipe(cosmetic, "Decorated table", 60, Map.of(), -1, List.of(), false),
            recipe(hidden, "Hidden table", 70, Map.of(), -1, List.of(), true)),
            List.of(rule(hotspot, oak, "table", true, true), rule(hotspot, teak, "table", true, true),
                rule(hotspot, cosmetic, "decoration", true, true), rule(hotspot, hidden, "table", true, true)));
        FurnitureCatalog.Placement placement = placement(hotspot, oak, true);

        assertTrue(engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, false, Set.of(), false).isEmpty());

        List<UpgradeOption> options = engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(), false);
        assertEquals(1, options.size());
        UpgradeOption option = options.get(0);
        assertEquals(teak, option.targetRowId);
        assertEquals(Map.of(ItemID.PLANK_TEAK, 4), option.materials);
        assertTrue(option.replacement);
        assertTrue(option.removeDecoration);
    }

    @Test
    public void armourReplacementsUseSmithingTiersAtTheSameConstructionLevel()
    {
        int hotspot = 6065;
        List<Integer> tiers = List.of(5690, 5691, 5692);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, tiers),
            List.of(tierRecipe(5690, "Mithril armour", 28, Skill.SMITHING, 68),
                tierRecipe(5691, "Adamantite armour", 28, Skill.SMITHING, 88),
                tierRecipe(5692, "Runite armour", 28, Skill.SMITHING, 99)),
            List.of(rule(hotspot, 5690, "default", true, true), rule(hotspot, 5691, "default", true, true),
                rule(hotspot, 5692, "default", true, true)));
        FurnitureCatalog.Placement mithril = placement(hotspot, 5690, false);
        ToIntFunction<Skill> smithing88 = skill -> skill == Skill.SMITHING ? 88 : 0;
        ToIntFunction<Skill> smithing99 = skill -> skill == Skill.SMITHING ? 99 : 0;

        assertEquals(Set.of(5691), targetRows(engine.options(mithril, 28, smithing88, false, 0,
            true, Set.of(), false)));
        List<UpgradeOption> options = engine.options(mithril, 28, smithing99, false, 0, true, Set.of(), false);
        assertEquals(List.of(5691, 5692), options.stream().map(option -> option.targetRowId).collect(Collectors.toList()));
        assertEquals(List.of(88, 99), options.stream().map(option -> option.secondarySkillLevel).collect(Collectors.toList()));
        assertTrue(options.stream().allMatch(option -> option.replacement && option.requiredConstruction == 28));
        assertTrue(engine.options(mithril, 28, smithing99, false, 0, false, Set.of(), false).isEmpty());
        assertTrue(engine.options(placement(hotspot, 5692, false), 28, smithing99, false, 0,
            true, Set.of(), false).isEmpty());
    }

    @Test
    public void runeCaseReplacementsUseRunecraftTiersAtTheSameConstructionLevel()
    {
        int hotspot = 6067;
        List<Integer> tiers = List.of(5696, 5697, 5698);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, tiers),
            List.of(tierRecipe(5696, "Rune case 1", 41, Skill.RUNECRAFT, 14),
                tierRecipe(5697, "Rune case 2", 41, Skill.RUNECRAFT, 44),
                tierRecipe(5698, "Rune case 3", 41, Skill.RUNECRAFT, 90)),
            List.of(rule(hotspot, 5696, "default", true, true), rule(hotspot, 5697, "default", true, true),
                rule(hotspot, 5698, "default", true, true)));
        FurnitureCatalog.Placement middleCase = placement(hotspot, 5697, false);
        ToIntFunction<Skill> runecraft90 = skill -> skill == Skill.RUNECRAFT ? 90 : 0;

        List<UpgradeOption> options = engine.options(middleCase, 41, runecraft90, false, 0, true, Set.of(), false);
        assertEquals(Set.of(5698), targetRows(options));
        assertEquals(90, options.get(0).secondarySkillLevel);
        assertTrue(options.get(0).replacement);
        assertTrue(engine.options(middleCase, 40, runecraft90, false, 0, true, Set.of(), false).isEmpty());
    }

    @Test
    public void materialFiltersUseTheCostOfEachAvailableUpgrade()
    {
        int hotspot = 6;
        int installed = 60;
        int plain = 61;
        int goldLeaf = 62;
        int marble = 63;
        int condensedGold = 64;
        int magicStone = 65;
        int mixed = 66;
        Map<Integer, Integer> plainMaterials = Map.of(ItemID.PLANK_TEAK, 4);
        Map<Integer, Integer> expensiveMaterials = Map.of(
            ItemID.GOLD_LEAF, 1, ItemID.MARBLE_BLOCK, 1, ItemID.POH_CONDENSED_GOLD, 1, ItemID.POH_MAGIC_CRYSTAL, 1);
        List<Integer> hotspotRows = List.of(installed, plain, goldLeaf, marble, condensedGold, magicStone, mixed);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, hotspotRows),
            List.of(recipe(installed, "Current furniture", 50, expensiveMaterials, -1, List.of(), false),
                recipe(plain, "Plain upgrade", 60, plainMaterials, -1, List.of(1), false),
                recipe(goldLeaf, "Gilded upgrade", 65, Map.of(ItemID.GOLD_LEAF, 1), -1, List.of(1), false),
                recipe(marble, "Marble upgrade", 70, Map.of(ItemID.MARBLE_BLOCK, 1), -1, List.of(1), false),
                recipe(condensedGold, "Gold upgrade", 75, Map.of(ItemID.POH_CONDENSED_GOLD, 1), -1, List.of(1), false),
                recipe(magicStone, "Magic stone replacement", 80, Map.of(ItemID.POH_MAGIC_CRYSTAL, 1),
                    -1, List.of(), false),
                recipe(mixed, "Mixed upgrade", 85, expensiveMaterials, -1, List.of(1), false)),
            List.of(rule(hotspot, installed, "furniture", true, false), rule(hotspot, plain, "furniture", true, false),
                rule(hotspot, goldLeaf, "furniture", true, false), rule(hotspot, marble, "furniture", true, false),
                rule(hotspot, condensedGold, "furniture", true, false),
                rule(hotspot, magicStone, "furniture", true, true), rule(hotspot, mixed, "furniture", true, false)));
        FurnitureCatalog.Placement placement = placement(hotspot, installed, false);

        assertEquals(Set.of(plain, goldLeaf, marble, condensedGold, magicStone, mixed), targetRows(
            engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(), false)));
        assertEquals(Set.of(plain, marble, condensedGold, magicStone), targetRows(
            engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(ItemID.GOLD_LEAF), false)));
        assertEquals(Set.of(plain, goldLeaf, condensedGold, magicStone), targetRows(
            engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(ItemID.MARBLE_BLOCK), false)));
        assertEquals(Set.of(plain, goldLeaf, marble, magicStone), targetRows(
            engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(ItemID.POH_CONDENSED_GOLD), false)));
        assertEquals(Set.of(plain, goldLeaf, marble, condensedGold), targetRows(
            engine.options(placement, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(ItemID.POH_MAGIC_CRYSTAL), false)));

        List<UpgradeOption> plainOptions = engine.options(placement, 99, NO_OTHER_LEVELS,
            false, 0, true, expensiveMaterials.keySet(), false);
        assertEquals(1, plainOptions.size());
        assertEquals(plain, plainOptions.get(0).targetRowId);
        assertEquals(plainMaterials, plainOptions.get(0).materials);
    }

    @Test
    public void eventReplacementsAreOptInAndAnInstalledRewardDoesNotBlockAnOrdinaryRoute()
    {
        int hotspot = 6031;
        int rug = 5525;
        int opulent = 5526;
        int deadman = 5527;
        int ragingEchoes = 5528;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(5524, rug, opulent, deadman, ragingEchoes)),
            List.of(recipe(rug, "Rug", 13, Map.of(ItemID.CLOTH, 4), -1, List.of(), false),
                recipe(opulent, "Opulent rug", 65, Map.of(ItemID.CLOTH, 4, ItemID.GOLD_LEAF, 1), -1, List.of(), false),
                recipe(deadman, "Deadman rug", 28, Map.of(ItemID.CLOTH, 4, ItemID.DEADMAN_RUG, 1),
                    -1, List.of(), false),
                recipe(ragingEchoes, "Raging Echoes rug", 73, Map.of(ItemID.CLOTH, 4, ItemID.LEAGUE_5_RUG, 1),
                    -1, List.of(), false)),
            List.of(rule(hotspot, rug, "rug", true, true), rule(hotspot, opulent, "rug", true, true),
                new FurnitureCatalog.Rule(hotspot, deadman, "rug", true, true, true, deadman),
                new FurnitureCatalog.Rule(hotspot, ragingEchoes, "rug", true, true, true, ragingEchoes)));
        FurnitureCatalog.Placement ordinaryRug = placement(hotspot, rug, false);
        FurnitureCatalog.Placement eventRug = placement(hotspot, deadman, false);

        assertEquals(Set.of(opulent), targetRows(
            engine.options(ordinaryRug, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(), false)));
        assertEquals(Set.of(opulent, deadman, ragingEchoes), targetRows(
            engine.options(ordinaryRug, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(), true)));
        assertEquals(Set.of(deadman, ragingEchoes), targetRows(
            engine.options(ordinaryRug, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(ItemID.GOLD_LEAF), true)));
        assertEquals(Set.of(opulent), targetRows(
            engine.options(eventRug, 99, NO_OTHER_LEVELS, false, 0, true, Set.of(), false)));
    }

    @Test
    public void eventUpgradeCanBeShownWithoutEnablingReplacements()
    {
        int hotspot = 6075;
        int marble = 5739;
        int flames = 7025;
        List<Integer> hotspotRows = List.of(5733, 5734, 5735, 5736, 5737, 5738, marble);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, hotspotRows),
            List.of(recipe(marble, "Marble burners", 69, Map.of(ItemID.MARBLE_BLOCK, 2, ItemID.STEEL_BAR, 2),
                    -1, List.of(), false),
                recipe(flames, "Flames of Lloigh-enn", 1, Map.of(ItemID.BINGO_TORCH_SCROLL, 1), -1, List.of(7), true)),
            List.of(rule(hotspot, marble, "lamp", true, true),
                new FurnitureCatalog.Rule(hotspot, flames, "lamp", true, false, true, flames)));
        FurnitureCatalog.Placement burner = placement(hotspot, marble, false);

        assertTrue(engine.options(burner, 99, NO_OTHER_LEVELS, false, 0, false, Set.of(), false).isEmpty());

        List<UpgradeOption> options = engine.options(burner, 99, NO_OTHER_LEVELS, false, 0, false,
            Set.of(ItemID.MARBLE_BLOCK), true);
        assertEquals(1, options.size());
        assertEquals(flames, options.get(0).targetRowId);
        assertFalse(options.get(0).replacement);
    }

    @Test
    public void scryingPoolScrollIsADistinctOptionalFinish()
    {
        int hotspot = 6090;
        int focus = 5798;
        int pool = 5800;
        int styledPool = 5801;
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(focus, 5799, pool, styledPool)),
            List.of(recipe(focus, "Teleport focus", 50, Map.of(ItemID.LIMESTONEBRICK, 2), -1, List.of(), false),
                recipe(pool, "Scrying pool", 80, Map.of(ItemID.MARBLE_BLOCK, 4), -1, List.of(), false),
                recipe(styledPool, "Scrying pool", 1, Map.of(ItemID.LEAGUE_5_SCRYING_SCROLL, 1),
                    -1, List.of(3), true)),
            List.of(rule(hotspot, focus, "default", true, true), rule(hotspot, pool, "default", true, true),
                new FurnitureCatalog.Rule(hotspot, styledPool, "default", true, false, true, pool)));
        FurnitureCatalog.Placement empty =
            new FurnitureCatalog.Placement(hotspot, 0, false, false, 0, "Centrepiece space");
        assertEquals(Set.of(focus, pool), targetRows(engine.options(empty, 80, NO_OTHER_LEVELS, false, 0,
            true, Set.of(), false)));

        List<UpgradeOption> choices = engine.options(empty, 80, NO_OTHER_LEVELS, false, 0, true, Set.of(), true);
        assertEquals(Set.of(focus, pool, styledPool), targetRows(choices));
        UpgradeOption styledPlan = target(choices, styledPool);
        assertEquals("Raging Echoes scrying pool", styledPlan.targetName);
        assertEquals(80, styledPlan.requiredConstruction);
        assertEquals(Map.of(ItemID.MARBLE_BLOCK, 4, ItemID.LEAGUE_5_SCRYING_SCROLL, 1), styledPlan.materials);
        assertEquals(List.of(pool, pool), stepRows(styledPlan));
        assertTrue(styledPlan.requirements.contains("Use the scroll"));

        UpgradeOption applyScroll = target(engine.options(placement(hotspot, pool, false), 1, NO_OTHER_LEVELS,
            false, 0, false, Set.of(ItemID.MARBLE_BLOCK), true), styledPool);
        assertEquals(1, applyScroll.requiredConstruction);
        assertEquals(0, applyScroll.secondarySkillLevel);
        assertEquals(Map.of(ItemID.LEAGUE_5_SCRYING_SCROLL, 1), applyScroll.materials);

        List<UpgradeOption> replacements = engine.options(placement(hotspot, focus, false), 80, NO_OTHER_LEVELS,
            false, 0, true, Set.of(), true);
        assertEquals(Set.of(pool, styledPool), targetRows(replacements));
        assertTrue(target(replacements, styledPool).replacement);
        assertEquals(styledPlan.materials, target(replacements, styledPool).materials);

        assertTrue(engine.options(placement(hotspot, styledPool, false), 99, NO_OTHER_LEVELS,
            false, 0, true, Set.of(), true).isEmpty());
    }

    @Test
    public void appliedSpiritTreeScrollKeepsOrdinaryRoutesAndSkipsReapplication()
    {
        int hotspot = 6133;
        int tree = 5970;
        int ring = 5971;
        int treeAndRing = 5972;
        int styledTree = 5975;
        int styledTreeAndRing = 5974;
        Map<Integer, Integer> treeMaterials = Map.of(ItemID.PLANTPOT_SPIRIT_TREE_SAPLING, 1);
        Map<Integer, Integer> ringMaterials = Map.of(ItemID.BITTERCAP_MUSHROOM, 10, ItemID.POH_FAIRY_ENCHANTMENT, 1);
        Map<Integer, Integer> bothMaterials = Map.of(ItemID.PLANTPOT_SPIRIT_TREE_SAPLING, 1,
            ItemID.BITTERCAP_MUSHROOM, 10, ItemID.POH_FAIRY_ENCHANTMENT, 1);
        Map<Integer, Integer> scroll = Map.of(ItemID.LEAGUE_5_SPIRIT_TREE_SCROLL, 1);
        UpgradeEngine engine = new UpgradeEngine(Map.of(hotspot, List.of(tree, ring, treeAndRing, 5973,
            styledTree, styledTreeAndRing)),
            List.of(new UpgradeEngine.Recipe(tree, "Spirit tree", Map.of(Skill.CONSTRUCTION, 75, Skill.FARMING, 83),
                    treeMaterials, -1, List.of(), false),
                recipe(ring, "Fairy ring", 85, ringMaterials, -1, List.of(), false),
                new UpgradeEngine.Recipe(treeAndRing, "Spirit tree & fairy ring",
                    Map.of(Skill.CONSTRUCTION, 95, Skill.FARMING, 83), bothMaterials, -1, List.of(), false),
                recipe(styledTree, "Raging Echoes Spirit tree", 1, scroll, -1, List.of(1), true),
                recipe(styledTreeAndRing, "Raging Echoes Spirit tree & fairy ring", 1, scroll, -1, List.of(3), true)),
            List.of(rule(hotspot, tree, "garden-teleport", false, true),
                rule(hotspot, ring, "garden-teleport", false, true),
                rule(hotspot, treeAndRing, "garden-teleport", false, true),
                new FurnitureCatalog.Rule(hotspot, styledTree, "garden-teleport", false, false, true, tree),
                new FurnitureCatalog.Rule(hotspot, styledTreeAndRing, "garden-teleport", false, false, true, treeAndRing)));
        ToIntFunction<Skill> farming83 = skill -> skill == Skill.FARMING ? 83 : 0;
        FurnitureCatalog.Placement ordinary = placement(hotspot, tree, false);
        FurnitureCatalog.Placement styled = placement(hotspot, styledTree, true);
        assertEquals(tree, engine.installedTier(ordinary));
        assertEquals(tree, engine.installedTier(styled));
        assertEquals(0, engine.installedTier(placement(hotspot, 0, false)));
        assertEquals(styledTree, engine.installedTier(placement(123, styledTree, true)));
        List<UpgradeOption> ordinaryTargets = engine.options(ordinary, 95, farming83, false, 0,
            true, Set.of(), false);
        List<UpgradeOption> styledTargets = engine.options(styled, 95, farming83, false, 0,
            true, Set.of(), false);
        assertEquals(Set.of(ring, treeAndRing), targetRows(ordinaryTargets));
        assertEquals(targetRows(ordinaryTargets), targetRows(styledTargets));
        for (int targetRow : targetRows(ordinaryTargets))
        {
            assertEquals(target(ordinaryTargets, targetRow).materials, target(styledTargets, targetRow).materials);
        }

        List<UpgradeOption> scrolls = engine.options(ordinary, 95, farming83, false, 0, false, Set.of(), true);
        assertEquals(Set.of(styledTree), targetRows(scrolls));
        assertTrue(scrolls.get(0).requirements.contains("Use the scroll"));
        assertTrue(engine.options(styled, 95, farming83, false, 0, false, Set.of(), true).isEmpty());

        List<UpgradeOption> largerStyle = engine.options(styled, 95, farming83, false, 0, true, Set.of(), true);
        assertEquals(Set.of(ring, treeAndRing, styledTreeAndRing), targetRows(largerStyle));
        UpgradeOption plan = target(largerStyle, styledTreeAndRing);
        assertTrue(plan.replacement);
        assertEquals(95, plan.requiredConstruction);
        assertEquals(List.of(treeAndRing, treeAndRing), stepRows(plan));
        assertEquals(Integer.valueOf(1), plan.materials.get(ItemID.LEAGUE_5_SPIRIT_TREE_SCROLL));
    }

    private static UpgradeEngine.Recipe recipe(int row, String name, int level, Map<Integer, Integer> materials,
        int relativeSource, List<Integer> absoluteSources, boolean hidden)
    {
        return new UpgradeEngine.Recipe(row, name, Map.of(Skill.CONSTRUCTION, level), materials, relativeSource,
            absoluteSources, hidden);
    }

    private static UpgradeEngine.Recipe tierRecipe(int row, String name, int construction, Skill skill, int level)
    {
        return new UpgradeEngine.Recipe(row, name, Map.of(Skill.CONSTRUCTION, construction, skill, level),
            Map.of(), -1, List.of(), false);
    }

    private static FurnitureCatalog.Rule rule(int hotspot, int row, String progression, boolean sawEligible,
        boolean offerReplacement)
    {
        return new FurnitureCatalog.Rule(hotspot, row, progression, sawEligible, offerReplacement, false, row);
    }

    private static FurnitureCatalog.Placement placement(int hotspot, int row, boolean removeDecoration)
    {
        return new FurnitureCatalog.Placement(hotspot, row, false, removeDecoration, 1);
    }

    private static Set<Integer> targetRows(List<UpgradeOption> options)
    {
        return options.stream().map(option -> option.targetRowId).collect(Collectors.toSet());
    }
}
