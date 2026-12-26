package com.taobitk.foodoverhaul;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.event.entity.player.BonemealEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic in-game-day crop growth engine with offline & sleep catch-up:
 *   - Uses ServerLevel.getDayTime() so sleeping AND Nether/End trips advance growth accurately
 *   - 1 in-game day = 24,000 day ticks; zero per-tick scanning; O(1) chunk load guard
 *   - Rich Soil (farmersdelight:rich_soil_farmland / rich_soil) grants +30% speed (1.30x)
 */
public class CropGrowthHandler {
    public static final double TICKS_PER_DAY = 24000.0;
    public static final double RICH_SOIL_MULTIPLIER = 1.30; // +30% faster

    private static final ResourceLocation RICH_SOIL_FARMLAND = new ResourceLocation("farmersdelight", "rich_soil_farmland");
    private static final ResourceLocation RICH_SOIL = new ResourceLocation("farmersdelight", "rich_soil");

    private static final Map<String, Double> CROP_DAYS = new HashMap<>();
    static {
        // 1.5 in-game days
        CROP_DAYS.put("minecraft:wheat", 1.5);
        CROP_DAYS.put("minecraft:beetroots", 1.5);
        CROP_DAYS.put("minecraft:carrots", 1.5);
        CROP_DAYS.put("farmersdelight:rice", 1.5);
        CROP_DAYS.put("farmersdelight:rice_panicles", 1.5);
        // 2.0 in-game days
        CROP_DAYS.put("minecraft:potatoes", 2.0);
        CROP_DAYS.put("farmersdelight:onions", 2.0);
        // 2.5 in-game days
        CROP_DAYS.put("farmersdelight:cabbages", 2.5);
        CROP_DAYS.put("minecraft:pumpkin_stem", 2.5);
        CROP_DAYS.put("minecraft:melon_stem", 2.5);
        // 3.0 in-game days
        CROP_DAYS.put("farmersdelight:budding_tomatoes", 3.0);
        CROP_DAYS.put("farmersdelight:tomatoes", 3.0);
        // 3.5 in-game days
        CROP_DAYS.put("minecraft:nether_wart", 3.5);
    }

    private static boolean isTrackedCrop(BlockState state) {
        Block b = state.getBlock();
        if (b instanceof CropBlock || b instanceof NetherWartBlock || b instanceof StemBlock) return true;
        ResourceLocation rl = ForgeRegistries.BLOCKS.getKey(b);
        return rl != null && CROP_DAYS.containsKey(rl.toString());
    }

    private static IntegerProperty findAgeProperty(BlockState state) {
        for (Property<?> p : state.getProperties()) {
            if (p instanceof IntegerProperty ip && "age".equals(p.getName())) {
                return ip;
            }
        }
        return null;
    }

    private static int maxValue(IntegerProperty prop) {
        int max = 0;
        for (Integer v : prop.getPossibleValues()) {
            if (v > max) max = v;
        }
        return max;
    }

    private static double getGrowthDays(Block block) {
        ResourceLocation rl = ForgeRegistries.BLOCKS.getKey(block);
        if (rl != null) {
            Double d = CROP_DAYS.get(rl.toString());
            if (d != null) return d;
        }
        return 2.0; // safe default for other CropBlocks
    }

    private static double soilMultiplier(ServerLevel level, BlockPos cropPos) {
        Block b1 = level.getBlockState(cropPos.below()).getBlock();
        ResourceLocation k1 = ForgeRegistries.BLOCKS.getKey(b1);
        if (RICH_SOIL_FARMLAND.equals(k1) || RICH_SOIL.equals(k1)) return RICH_SOIL_MULTIPLIER;

        // 2-tall crops like RicePaniclesBlock or TomatoVineBlock check 2 blocks down too
        Block b2 = level.getBlockState(cropPos.below(2)).getBlock();
        ResourceLocation k2 = ForgeRegistries.BLOCKS.getKey(b2);
        if (RICH_SOIL_FARMLAND.equals(k2) || RICH_SOIL.equals(k2)) return RICH_SOIL_MULTIPLIER;
        return 1.0;
    }

    private static double totalGrowthTicks(ServerLevel level, BlockPos pos, Block block) {
        return (getGrowthDays(block) * TICKS_PER_DAY) / soilMultiplier(level, pos);
    }

    @SubscribeEvent
    public void onCropPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockState state = event.getPlacedBlock();
        if (!isTrackedCrop(state)) return;

        IntegerProperty ageProp = findAgeProperty(state);
        if (ageProp == null) return;
        int age = state.getValue(ageProp);
        int max = maxValue(ageProp);
        if (age >= max) return;

        BlockPos pos = event.getPos();
        long now = level.getDayTime();
        double total = totalGrowthTicks(level, pos, state.getBlock());
        long backTicks = (long) Math.floor((age / (double) max) * total);
        CropGrowthSavedData.get(level).setAnchor(pos.getX() >> 4, pos.getZ() >> 4, pos.asLong(), now - backTicks);
    }

    @SubscribeEvent
    public void onCropBroken(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!isTrackedCrop(event.getState())) return;
        BlockPos pos = event.getPos();
        CropGrowthSavedData.get(level).remove(pos.getX() >> 4, pos.getZ() >> 4, pos.asLong());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onCropGrowPre(BlockEvent.CropGrowEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockState state = event.getState();
        if (!isTrackedCrop(state)) return;

        IntegerProperty ageProp = findAgeProperty(state);
        if (ageProp == null) return;
        int currentAge = state.getValue(ageProp);
        int max = maxValue(ageProp);

        BlockPos pos = event.getPos();
        CropGrowthSavedData data = CropGrowthSavedData.get(level);
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        long ck = ChunkPos.asLong(cx, cz);
        long posLong = pos.asLong();
        long now = level.getDayTime();

        double total = totalGrowthTicks(level, pos, state.getBlock());
        long anchor = data.getAnchor(ck, posLong);
        if (anchor == Long.MIN_VALUE || now < anchor) {
            // Untracked crop or backwards /time set: re-anchor cleanly from current age
            long backTicks = (long) Math.floor((currentAge / (double) max) * total);
            anchor = now - backTicks;
            data.setAnchor(cx, cz, posLong, anchor);
        }

        double elapsed = Math.max(0.0, (double) (now - anchor));
        int expectedAge = Math.min(max, (int) Math.floor((elapsed / total) * max));

        if (currentAge >= max) {
            // Special transitions when already at max stage (e.g., StemBlock bearing fruit, BuddingTomato growing vine, Rice growing panicles)
            if (elapsed >= total + (total / max)) {
                data.remove(cx, cz, posLong);
                event.setResult(Event.Result.ALLOW);
            } else {
                event.setResult(Event.Result.DENY);
            }
            return;
        }

        if (expectedAge > currentAge) {
            if (expectedAge == currentAge + 1) {
                if (expectedAge >= max) data.remove(cx, cz, posLong);
                event.setResult(Event.Result.ALLOW);
            } else {
                // Multi-stage catch-up directly
                level.setBlock(pos, state.setValue(ageProp, expectedAge), 2);
                if (expectedAge >= max) data.remove(cx, cz, posLong);
                event.setResult(Event.Result.DENY);
            }
        } else {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBonemeal(BonemealEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState before = event.getBlock();
        if (!isTrackedCrop(before)) return;

        // Defer 1 tick to observe final post-bonemeal blockstate age cleanly
        level.getServer().execute(() -> {
            BlockState after = level.getBlockState(pos);
            int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
            CropGrowthSavedData data = CropGrowthSavedData.get(level);
            if (!isTrackedCrop(after)) {
                data.remove(cx, cz, pos.asLong());
                return;
            }
            IntegerProperty ageProp = findAgeProperty(after);
            if (ageProp == null) return;
            int age = after.getValue(ageProp);
            int max = maxValue(ageProp);
            if (age >= max) {
                data.remove(cx, cz, pos.asLong());
            } else {
                double total = totalGrowthTicks(level, pos, after.getBlock());
                long backTicks = (long) Math.floor((age / (double) max) * total);
                data.setAnchor(cx, cz, pos.asLong(), level.getDayTime() - backTicks);
            }
        });
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkPos cpos = event.getChunk().getPos();
        long ck = cpos.toLong();
        CropGrowthSavedData data = CropGrowthSavedData.get(level);
        if (!data.hasChunk(ck)) return; // O(1) instant exit for 99.9% of chunks

        // Defer catch-up to server tick queue so chunk is fully readable/writable
        level.getServer().execute(() -> catchUpChunk(level, cpos.x, cpos.z, data));
    }

    @SubscribeEvent
    public void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        level.getServer().execute(() -> catchUpLoadedChunks(level));
    }

    @SubscribeEvent
    public void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        level.getServer().execute(() -> catchUpLoadedChunks(level));
    }

    public static void catchUpLoadedChunks(ServerLevel level) {
        CropGrowthSavedData data = CropGrowthSavedData.get(level);
        if (data.allChunks().isEmpty()) return;

        List<Long> loadedKeys = new ArrayList<>();
        for (Long2ObjectMap.Entry<Long2LongMap> e : data.allChunks().long2ObjectEntrySet()) {
            long ck = e.getLongKey();
            if (level.hasChunk(ChunkPos.getX(ck), ChunkPos.getZ(ck))) {
                loadedKeys.add(ck);
            }
        }
        for (long ck : loadedKeys) {
            catchUpChunk(level, ChunkPos.getX(ck), ChunkPos.getZ(ck), data);
        }
    }

    public static void catchUpChunk(ServerLevel level, int cx, int cz, CropGrowthSavedData data) {
        long ck = ChunkPos.asLong(cx, cz);
        Long2LongMap map = data.getChunkCrops(ck);
        if (map == null || map.isEmpty()) return;

        long now = level.getDayTime();
        List<Long> toRemove = null;

        for (Long2LongMap.Entry e : map.long2LongEntrySet()) {
            long posLong = e.getLongKey();
            long anchor = e.getLongValue();
            BlockPos pos = BlockPos.of(posLong);
            if (!level.isLoaded(pos)) continue;

            BlockState state = level.getBlockState(pos);
            if (!isTrackedCrop(state)) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(posLong);
                continue;
            }
            IntegerProperty ageProp = findAgeProperty(state);
            if (ageProp == null) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(posLong);
                continue;
            }
            int currentAge = state.getValue(ageProp);
            int max = maxValue(ageProp);
            double total = totalGrowthTicks(level, pos, state.getBlock());
            if (now < anchor) {
                long backTicks = (long) Math.floor((currentAge / (double) max) * total);
                anchor = now - backTicks;
                e.setValue(anchor);
                data.setDirty();
            }
            double elapsed = Math.max(0.0, (double) (now - anchor));
            int expectedAge = Math.min(max, (int) Math.floor((elapsed / total) * max));

            if (expectedAge > currentAge) {
                level.setBlock(pos, state.setValue(ageProp, expectedAge), 2);
            }
            if (expectedAge >= max || currentAge >= max) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(posLong);
            }
        }

        if (toRemove != null) {
            for (long p : toRemove) {
                data.remove(cx, cz, p);
            }
        }
    }
}
