package com.taobitk.chestguard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Locks unopened loot containers (RandomizableContainerBlockEntity with non-null lootTable)
 * while any alive Monster is within 10 blocks.
 * Blocks opening, breaking, hopper placement directly below/adjacent, and explosions.
 * Player-placed chests and already-opened chests (lootTable == null) are unaffected.
 */
@Mod(ChestGuardMod.MOD_ID)
public class ChestGuardMod {
    public static final String MOD_ID = "chest_guard";
    public static final double LOCK_RADIUS = 10.0D;
    public static final double LOCK_VERTICAL_DOWN = 2.0D;
    public static final double LOCK_VERTICAL_UP = 4.0D;
    public static final int GLOW_TICKS = 80;

    private static final Field LOOT_TABLE_FIELD = resolveLootTableField();

    public ChestGuardMod() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    private static Field resolveLootTableField() {
        try {
            return ObfuscationReflectionHelper.findField(RandomizableContainerBlockEntity.class, "f_59605_");
        } catch (RuntimeException ignored) {
            return ObfuscationReflectionHelper.findField(RandomizableContainerBlockEntity.class, "lootTable");
        }
    }

    public static boolean isUnopenedLootContainer(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof RandomizableContainerBlockEntity container)) return false;
        try {
            ResourceLocation table = (ResourceLocation) LOOT_TABLE_FIELD.get(container);
            return table != null;
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    public static List<Monster> getBlockingMonsters(ServerLevel level, BlockPos pos) {
        AABB box = new AABB(
                pos.getX() - LOCK_RADIUS,
                pos.getY() - LOCK_VERTICAL_DOWN,
                pos.getZ() - LOCK_RADIUS,
                pos.getX() + 1.0D + LOCK_RADIUS,
                pos.getY() + 1.0D + LOCK_VERTICAL_UP,
                pos.getZ() + 1.0D + LOCK_RADIUS
        );
        return level.getEntitiesOfClass(Monster.class, box, Monster::isAlive);
    }

    private static void notifyLocked(ServerLevel level, BlockPos pos, Player player, List<Monster> mobs, String action) {
        for (Monster mob : mobs) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false, true));
        }
        level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.8f, 1.0f);
        if (player != null) {
            player.displayClientMessage(
                    Component.literal("§cCòn " + mobs.size() + " quái vật gần rương! Hãy tiêu diệt trước khi " + action + " rương."),
                    true
            );
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        Player player = event.getEntity();
        if (player.isCreative()) return;

        BlockPos pos = event.getPos();
        if (!isUnopenedLootContainer(serverLevel, pos)) return;

        List<Monster> mobs = getBlockingMonsters(serverLevel, pos);
        if (!mobs.isEmpty()) {
            event.setCanceled(true);
            notifyLocked(serverLevel, pos, player, mobs, "mở");
        }
    }

    @SubscribeEvent
    public void onBreakBlock(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        Player player = event.getPlayer();
        if (player != null && player.isCreative()) return;

        BlockPos pos = event.getPos();
        if (!isUnopenedLootContainer(serverLevel, pos)) return;

        List<Monster> mobs = getBlockingMonsters(serverLevel, pos);
        if (!mobs.isEmpty()) {
            event.setCanceled(true);
            notifyLocked(serverLevel, pos, player, mobs, "phá");
        }
    }

    @SubscribeEvent
    public void onPlaceHopper(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        if (!event.getPlacedBlock().is(Blocks.HOPPER)) return;
        if (event.getEntity() instanceof Player p && p.isCreative()) return;

        BlockPos hopperPos = event.getPos();
        // Check container directly above hopper (classic hopper drain exploit) and adjacent sides
        BlockPos[] checkPositions = new BlockPos[]{
                hopperPos.above(),
                hopperPos.relative(Direction.NORTH),
                hopperPos.relative(Direction.SOUTH),
                hopperPos.relative(Direction.EAST),
                hopperPos.relative(Direction.WEST)
        };
        for (BlockPos targetPos : checkPositions) {
            if (!isUnopenedLootContainer(serverLevel, targetPos)) continue;
            List<Monster> mobs = getBlockingMonsters(serverLevel, targetPos);
            if (!mobs.isEmpty()) {
                event.setCanceled(true);
                Player player = (event.getEntity() instanceof Player p) ? p : null;
                notifyLocked(serverLevel, targetPos, player, mobs, "hút đồ từ");
                return;
            }
        }
    }

    @SubscribeEvent
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        event.getAffectedBlocks().removeIf(pos ->
                isUnopenedLootContainer(serverLevel, pos) && !getBlockingMonsters(serverLevel, pos).isEmpty()
        );
    }
}
