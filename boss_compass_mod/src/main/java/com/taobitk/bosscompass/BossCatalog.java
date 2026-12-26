package com.taobitk.bosscompass;

import java.util.List;

/**
 * Shared catalog of all 19 locatable boss structures (10 Epic + 9 Legendary).
 * BossAtlasScreen is locate-only; 1-click boss summoning happens on the world altars.
 */
public final class BossCatalog {

    public record Entry(String id, String structureId, String displayName, String subtitle, boolean legendary) {}

    public static final List<Entry> EPIC_BOSSES = List.of(
            new Entry("epic_arena",       "epic_mobs:arena",                  "Đấu Trường Arena",     "epic_mobs", false),
            new Entry("epic_bronzer",     "epic_mobs:bronzer_arena",          "Đấu Trường Bronzer",   "800 HP",    false),
            new Entry("epic_infernal",    "epic_mobs:infernal_arena",         "Đấu Trường Infernal",  "1,200 HP",  false),
            new Entry("epic_emerald",     "epic_mobs:emerald_fortress",       "Pháo Đài Lục Bảo",     "800-1,300", false),
            new Entry("epic_frost_tower", "epic_mobs:frost_tower",            "Tháp Băng",            "800-1,200", false),
            new Entry("epic_frost_cast",  "epic_mobs:frostminicastle",        "Lâu Đài Băng",         "1,800 HP",  false),
            new Entry("epic_pendragon",   "epic_mobs:pendragon_base",         "Căn Cứ Pendragon",     "epic_mobs", false),
            new Entry("epic_tech",        "epic_mobs:tech_warehouse",         "Kho Công Nghệ",        "1,200 HP",  false),
            new Entry("ess_withered",     "essence:fortress_of_withered",     "Pháo Đài Khô Héo",     "1,000 HP",  false),
            new Entry("ess_enlightened",  "essence:temple_of_enlightenment",  "Đền Giác Ngộ",         "1,000 HP",  false)
    );

    public static final List<Entry> LEGEND_BOSSES = List.of(
            new Entry("leg_vergil",  "efnbossesvjakr:vergildeviltower",           "Tháp Quỷ Vergil",      "1,400 HP", true),
            new Entry("leg_sekiro",  "efnbossesvjakr:sekiroashinacastlestructure","Lâu Đài Ashina",       "Sekiro",   true),
            new Entry("leg_sam",     "efnbossesvjakr:jetstreamsamstructure",      "Jetstream Sam",        "1,600 HP", true),
            new Entry("leg_kratos",  "efnbossesvjakr:peakolympusarena",           "Đỉnh Olympus",         "Kratos",   true),
            new Entry("leg_raiden",  "efnbossesvjakr:raiden_deatharena",          "Đấu Trường Raiden",    "1,600 HP", true),
            new Entry("leg_abyss",   "efnbossesvjakr:soulsoftheabyssfallinruin",  "Di Tích Vực Thẳm",     "900 HP",   true),
            new Entry("leg_jinwoo",  "efnbossesvjakr:sung_srank_dungoen",         "Hầm Ngục Hạng S",      "1,800 HP", true),
            new Entry("leg_knave",   "efnbossesvjakr:theknave_scattered_ruins",   "Di Tích The Knave",    "1,400 HP", true),
            new Entry("leg_vang",    "efnbossesvjakr:ruinedvangaurdportals",      "Cổng Vanguard",        "Mini-boss",true)
    );

    public static Entry findByStructure(String structureId) {
        for (Entry e : EPIC_BOSSES) if (e.structureId.equals(structureId)) return e;
        for (Entry e : LEGEND_BOSSES) if (e.structureId.equals(structureId)) return e;
        return null;
    }

    private BossCatalog() {}
}
