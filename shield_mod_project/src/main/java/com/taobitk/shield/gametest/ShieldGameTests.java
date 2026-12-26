package com.taobitk.shield.gametest;

import com.taobitk.shield.ShieldMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ShieldMod.MODID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = ShieldMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ShieldGameTests {

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        event.register(ShieldGameTests.class);
    }

    /**
     * Test 1: Kiểm tra CombatRulesMixin xem bùa Protection có bị giảm sức mạnh về 2%/cấp không.
     * - Vanilla gốc: 4%/cấp -> Sát thương 100 nhận EPF 4 (Prot IV) sẽ nhận 84.0f (giảm 16%).
     * - ShieldMod tùy chỉnh: 2%/cấp -> Sát thương 100 nhận EPF 4 (Prot IV) phải là 92.0f (giảm 8%).
     */
    @GameTest(template = "test_box")
    public static void testProtectionNerfFormula(GameTestHelper helper) {
        float initialDamage = 100.0f;
        float epf = 4.0f; // Protection IV
        float finalDamage = CombatRules.getDamageAfterMagicAbsorb(initialDamage, epf);

        helper.assertTrue(Math.abs(finalDamage - 92.0f) < 0.001f,
                "Lỗi CombatRulesMixin: Mong đợi 92.0f nhưng kết quả lại là: " + finalDamage);

        helper.succeed();
    }

    /**
     * Test 2: Kiểm tra khả năng gán và lưu trữ dữ liệu NBT giáp ảo trên Mock Player giả lập.
     */
    @GameTest(template = "test_box")
    public static void testShieldDataStorage(GameTestHelper helper) {
        Player player = helper.makeMockPlayer();
        CompoundTag nbt = player.getPersistentData();

        double testShield = 75.5;
        nbt.putDouble("shieldCurrent", testShield);
        nbt.putDouble("shieldMax", 100.0);

        helper.assertTrue(nbt.getDouble("shieldCurrent") == testShield,
                "Lỗi NBT: Giá trị shieldCurrent không khớp!");
        helper.assertTrue(nbt.getDouble("shieldMax") == 100.0,
                "Lỗi NBT: Giá trị shieldMax không khớp!");

        helper.succeed();
    }

    /**
     * Test 3: Kiểm tra cơ chế ShieldLogic với chuỗi sát thương Lava (4.0).
     */
    @GameTest(template = "test_box")
    public static void testLavaDamageAbsorption(GameTestHelper helper) {
        double shield = 50.0;
        int iframe = 0;
        float lastDamage = 0.0f;
        float lavaDamage = 4.0f;

        // Đòn 1: Nhận sát thương 4.0
        com.taobitk.shield.ShieldLogic.ShieldResult r1 = com.taobitk.shield.ShieldLogic.processDamage(
                shield, iframe, lastDamage, lavaDamage);
        helper.assertTrue(r1.canceled, "Lava đòn đầu phải canceled để bảo vệ máu");
        helper.assertTrue(Math.abs(r1.newShield - 46.0) < 0.001, "Khiên phải còn 46.0");
        helper.assertTrue(r1.newIframe == 8, "Iframe phải là 8 ticks (0.4s)");

        // Đòn 2 (cùng chu kỳ): Đốt tiếp 4.0 trong lúc còn iframe (ví dụ tick 5)
        com.taobitk.shield.ShieldLogic.ShieldResult r2 = com.taobitk.shield.ShieldLogic.processDamage(
                r1.newShield, 5, r1.newLastDamage, lavaDamage);
        helper.assertTrue(r2.canceled, "Lava nhịp 2 phải canceled");
        helper.assertTrue(r2.ignoredByIframe, "Phải bị bỏ qua do iframe");
        helper.assertTrue(Math.abs(r2.newShield - 46.0) < 0.001, "Khiên giữ nguyên 46.0");

        helper.succeed();
    }
}
