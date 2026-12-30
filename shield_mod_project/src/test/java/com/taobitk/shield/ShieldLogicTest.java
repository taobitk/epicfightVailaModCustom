package com.taobitk.shield;

public class ShieldLogicTest {

    public static void main(String[] args) {
        testLavaDamageSimulation();
        testHigherDamageOverride();
        testShieldBreakScenario();
        testRegenFormula();
        testShieldOriginDamageReduction();
        System.out.println("ALL SHIELD TESTS PASSED SUCCESSFULLY!");
    }

    /**
     * Test 1: Mô phỏng đứng trong Lava (4.0 sát thương liên tục trong 30 ticks).
     * - Tick 0: Dính đòn đầu 4.0 -> Khiên từ 50.0 còn 46.0, iframe bật lên 20,
     * lastDamage = 4.0.
     * - Tick 1 -> Tick 19 (19 lần nhịp đòn 4.0 tiếp theo): Bị miễn nhiễm 100%,
     * khiên giữ nguyên 46.0!
     * - Tick 20: Hết iframe (về 0).
     * - Tick 21: Nhịp đốt tiếp theo 4.0 -> Khiên từ 46.0 còn 42.0, iframe bật lại
     * 20!
     */
    public static void testShieldOriginDamageReduction() {
        // Thường (không có origin_shield): nhận 20.0 -> trừ đủ 20.0
        ShieldLogic.ShieldResult rNorm = ShieldLogic.processDamage(50.0, 0, 0.0f, 20.0f, false);
        assertEquals(30.0, rNorm.newShield, "Không có origin_shield phải trừ đủ 20.0");
        assertEquals(20.0f, rNorm.effectiveDamage, "effectiveDamage thường = 20.0");

        // Hộ Khiên (origin_shield): nhận 20.0 -> miễn 20% -> trừ 16.0
        ShieldLogic.ShieldResult rOrig = ShieldLogic.processDamage(50.0, 0, 0.0f, 20.0f, true);
        assertEquals(34.0, rOrig.newShield, "origin_shield phải miễn 20% (trừ 16.0 -> còn 34.0)");
        assertEquals(16.0f, rOrig.effectiveDamage, "effectiveDamage origin_shield = 16.0");

        // Vỡ khiên có origin_shield: còn 10.0, nhận 20.0 (giảm còn 16.0) -> vỡ, dư 6.0
        ShieldLogic.ShieldResult rBreak = ShieldLogic.processDamage(10.0, 0, 0.0f, 20.0f, true);
        assertEquals(true, rBreak.shieldBroken, "Khiên phải vỡ khi 16.0 > 10.0");
        assertEquals(0.0, rBreak.newShield, "Khiên vỡ về 0");
        assertEquals(6.0f, rBreak.leftoverDamage, "Sát thương dư phải là 6.0");
        System.out.println("-> Test 5 (Shield Origin 20% DR): PASSED");
    }

    public static void testLavaDamageSimulation() {
        double shield = 50.0;
        int iframe = 0;
        float lastDamage = 0.0f;
        float lavaDamage = 4.0f;

        // Tick 0: Bị đốt đòn đầu
        ShieldLogic.ShieldResult r0 = ShieldLogic.processDamage(shield, iframe, lastDamage, lavaDamage);
        assertEquals(true, r0.canceled, "Lava đòn đầu phải bị hủy để bảo vệ máu");
        assertEquals(46.0, r0.newShield, "Khiên phải còn 46.0");
        assertEquals(8, r0.newIframe, "Iframe phải kích hoạt 8 ticks (0.4s)");
        assertEquals(4.0f, r0.newLastDamage, "lastDamage phải là 4.0");

        shield = r0.newShield;
        iframe = r0.newIframe;
        lastDamage = r0.newLastDamage;

        // Mô phỏng tick 1 đến tick 7: Lava tiếp tục đốt đòn 4.0 trong 8 ticks
        for (int t = 1; t < 8; t++) {
            iframe--; // Mỗi tick trôi qua
            ShieldLogic.ShieldResult rTick = ShieldLogic.processDamage(shield, iframe, lastDamage, lavaDamage);
            assertEquals(true, rTick.canceled, "Lava trong iframe phải bị hủy hoàn toàn");
            assertEquals(true, rTick.ignoredByIframe, "Phải được đánh dấu là ignoredByIframe");
            assertEquals(0.0f, rTick.effectiveDamage, "Sát thương vào khiên phải là 0");
            assertEquals(46.0, rTick.newShield, "Khiên phải giữ nguyên 46.0 không mất thêm");
        }

        // Tick 8: Hết iframe
        iframe--; // về 0
        lastDamage = 0.0f; // reset khi hết iframe
        assertEquals(0, iframe, "Iframe phải về 0 sau 8 ticks");

        // Tick 9: Bị đốt nhịp chu kỳ mới sau 0.4 giây
        ShieldLogic.ShieldResult rNewCycle = ShieldLogic.processDamage(shield, iframe, lastDamage, lavaDamage);
        assertEquals(true, rNewCycle.canceled, "Đòn chu kỳ mới phải bảo vệ máu");
        assertEquals(42.0, rNewCycle.newShield, "Khiên phải giảm từ 46.0 xuống 42.0");
        assertEquals(8, rNewCycle.newIframe, "Iframe phải được đặt lại 8 ticks");
        System.out.println("-> Test 1 (Lava Simulation): PASSED");
    }

    /**
     * Test 2: Mô phỏng đòn đánh mạnh hơn đè lên trong cùng chu kỳ 8 ticks.
     * - Đang bị Lava đốt 4.0 -> Khiên từ 100 còn 96.0, iframe = 8, lastDamage =
     * 4.0.
     * - Nhện cắn 2.0 -> Bỏ qua (0 dame), khiên vẫn 96.0.
     * - Creeper nổ 14.0 -> Chỉ trừ phần chênh lệch (14.0 - 4.0 = 10.0) -> Khiên còn
     * 86.0!
     * - Nhện lại cắn 2.0 -> Bỏ qua (0 dame) vì 2.0 <= 14.0.
     * - Lava lại đốt 4.0 -> Bỏ qua (0 dame) vì 4.0 <= 14.0.
     */
    public static void testHigherDamageOverride() {
        double shield = 100.0;
        int iframe = 0;
        float lastDamage = 0.0f;

        // 1. Lava đốt 4.0
        ShieldLogic.ShieldResult r1 = ShieldLogic.processDamage(shield, iframe, lastDamage, 4.0f);
        assertEquals(96.0, r1.newShield, "Khiên còn 96.0");
        shield = r1.newShield;
        iframe = r1.newIframe;
        lastDamage = r1.newLastDamage;

        // 2. Nhện cắn 2.0 trong lúc còn iframe (iframe = 6)
        iframe = 6;
        ShieldLogic.ShieldResult r2 = ShieldLogic.processDamage(shield, iframe, lastDamage, 2.0f);
        assertEquals(0.0f, r2.effectiveDamage, "Nhện cắn 2.0 <= 4.0 không gây dame");
        assertEquals(96.0, r2.newShield, "Khiên vẫn còn 96.0");

        // 3. Creeper nổ 14.0 trong lúc còn iframe (iframe = 15)
        iframe = 15;
        ShieldLogic.ShieldResult r3 = ShieldLogic.processDamage(shield, iframe, lastDamage, 14.0f);
        assertEquals(10.0f, r3.effectiveDamage, "Chỉ trừ phần chênh lệch 14.0 - 4.0 = 10.0");
        assertEquals(86.0, r3.newShield, "Khiên còn 86.0");
        assertEquals(14.0f, r3.newLastDamage, "Đỉnh sát thương mới là 14.0");
        shield = r3.newShield;
        lastDamage = r3.newLastDamage;

        // 4. Lava đốt tiếp 4.0 trong lúc còn iframe (iframe = 10)
        iframe = 10;
        ShieldLogic.ShieldResult r4 = ShieldLogic.processDamage(shield, iframe, lastDamage, 4.0f);
        assertEquals(0.0f, r4.effectiveDamage, "Lava đốt 4.0 <= 14.0 không gây dame");
        assertEquals(86.0, r4.newShield, "Khiên vẫn còn 86.0");
        System.out.println("-> Test 2 (Higher Damage Override): PASSED");
    }

    /**
     * Test 3: Mô phỏng vỡ khiên khi sát thương vượt quá lượng khiên còn lại.
     */
    public static void testShieldBreakScenario() {
        double shield = 5.0;
        int iframe = 0;
        float lastDamage = 0.0f;

        // Đòn đánh 12.0 vào khiên 5.0
        ShieldLogic.ShieldResult r = ShieldLogic.processDamage(shield, iframe, lastDamage, 12.0f);
        assertEquals(false, r.canceled, "Khiên vỡ thì không cancel event hoàn toàn");
        assertEquals(0.0, r.newShield, "Khiên về 0");
        assertEquals(true, r.shieldBroken, "Đánh dấu khiên vỡ");
        assertEquals(7.0f, r.leftoverDamage, "Sát thương tràn vào máu phải là 12.0 - 5.0 = 7.0f");
        System.out.println("-> Test 3 (Shield Break Scenario): PASSED");
    }

    /**
     * Test 4: Kiểm tra công thức hồi khiên (đã nerf 50% mặc định):
     * Regen/s = ((HP * 15%) + (Armor * 5%) + (Toughness * 5%)) * 0.5
     */
    public static void testRegenFormula() {
        // 1. Giáp Da: HP 20, Armor 7, Toughness 0 -> 3.35 * 0.5 = 1.675/s
        double rDa = ShieldLogic.calculateRegenPerSecond(20.0, 7.0, 0.0);
        assertEquals(true, Math.abs(rDa - 1.675) < 0.0001, "Regen giáp da phải là 1.675/s");
        assertEquals(true, Math.abs(ShieldLogic.calculateRegenPerStep(20.0, 7.0, 0.0) - 0.1675) < 0.0001,
                "Regen per step giáp da phải là 0.1675");

        // 2. Giáp Sắt: HP 20, Armor 15, Toughness 0 -> 3.75 * 0.5 = 1.875/s
        double rSat = ShieldLogic.calculateRegenPerSecond(20.0, 15.0, 0.0);
        assertEquals(true, Math.abs(rSat - 1.875) < 0.0001, "Regen giáp sắt phải là 1.875/s");

        // 3. Kim Cương (HP 20): HP 20, Armor 20, Toughness 8 -> 4.40 * 0.5 = 2.20/s
        double rKC = ShieldLogic.calculateRegenPerSecond(20.0, 20.0, 8.0);
        assertEquals(true, Math.abs(rKC - 2.20) < 0.0001, "Regen kim cương HP 20 phải là 2.20/s");

        // 4. Netherite (HP 50): HP 50, Armor 20, Toughness 12 -> 9.10 * 0.5 = 4.55/s
        double rNether = ShieldLogic.calculateRegenPerSecond(50.0, 20.0, 12.0);
        assertEquals(true, Math.abs(rNether - 4.55) < 0.0001, "Regen netherite HP 50 phải là 4.55/s");

        // 5. Nhánh Hộ Khiên (origin_shield): x2 tốc độ mặc định -> về đúng 100% gốc (9.10/s)
        double rNetherOrigin = ShieldLogic.calculateRegenPerSecond(50.0, 20.0, 12.0, true);
        assertEquals(true, Math.abs(rNetherOrigin - 9.10) < 0.0001, "Regen Hộ Khiên netherite HP 50 phải là 9.10/s");
        double rSatOrigin = ShieldLogic.calculateRegenPerSecond(20.0, 15.0, 0.0, true);
        assertEquals(true, Math.abs(rSatOrigin - 3.75) < 0.0001, "Regen Hộ Khiên giáp sắt phải là 3.75/s");

        System.out.println("-> Test 4 (Regen Formula - 50% default / 2x origin_shield): PASSED");
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + " | Expected: " + expected + ", Actual: " + actual);
        }
    }
}
