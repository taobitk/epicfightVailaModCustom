package com.taobitk.foodoverhaul;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Memory-compact SavedData tracking planted crop anchor timestamps per chunk.
 * Uses fastutil primitive maps (16 bytes per actively growing crop) and
 * auto-evicts mature entries so finished farms consume 0 RAM.
 */
public class CropGrowthSavedData extends SavedData {
    private static final String DATA_NAME = "food_overhaul_crops";

    // chunkLong -> (blockPosLong -> anchorGameTime)
    private final Long2ObjectMap<Long2LongMap> chunkCrops = new Long2ObjectOpenHashMap<>();

    public static CropGrowthSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(CropGrowthSavedData::load, CropGrowthSavedData::new, DATA_NAME);
    }

    public static CropGrowthSavedData load(CompoundTag tag) {
        CropGrowthSavedData data = new CropGrowthSavedData();
        long[] packed = tag.getLongArray("entries");
        // Layout: [chunkKey, posLong, anchorTick, ...]
        for (int i = 0; i + 2 < packed.length; i += 3) {
            long chunkKey = packed[i];
            long posLong = packed[i + 1];
            long anchor = packed[i + 2];
            data.chunkCrops
                    .computeIfAbsent(chunkKey, k -> new Long2LongOpenHashMap())
                    .put(posLong, anchor);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        int total = 0;
        for (Long2LongMap map : chunkCrops.values()) {
            total += map.size();
        }
        long[] packed = new long[total * 3];
        int idx = 0;
        for (Long2ObjectMap.Entry<Long2LongMap> ce : chunkCrops.long2ObjectEntrySet()) {
            long ck = ce.getLongKey();
            for (Long2LongMap.Entry pe : ce.getValue().long2LongEntrySet()) {
                packed[idx++] = ck;
                packed[idx++] = pe.getLongKey();
                packed[idx++] = pe.getLongValue();
            }
        }
        tag.putLongArray("entries", packed);
        return tag;
    }

    public boolean hasChunk(long chunkKey) {
        Long2LongMap m = chunkCrops.get(chunkKey);
        return m != null && !m.isEmpty();
    }

    public Long2LongMap getChunkCrops(long chunkKey) {
        return chunkCrops.get(chunkKey);
    }

    public Long2ObjectMap<Long2LongMap> allChunks() {
        return chunkCrops;
    }

    public long getAnchor(long chunkKey, long posLong) {
        Long2LongMap m = chunkCrops.get(chunkKey);
        return (m != null && m.containsKey(posLong)) ? m.get(posLong) : Long.MIN_VALUE;
    }

    public void setAnchor(int chunkX, int chunkZ, long posLong, long anchorTick) {
        long ck = ChunkPos.asLong(chunkX, chunkZ);
        chunkCrops.computeIfAbsent(ck, k -> new Long2LongOpenHashMap()).put(posLong, anchorTick);
        setDirty();
    }

    public void remove(int chunkX, int chunkZ, long posLong) {
        long ck = ChunkPos.asLong(chunkX, chunkZ);
        Long2LongMap m = chunkCrops.get(ck);
        if (m != null && m.containsKey(posLong)) {
            m.remove(posLong);
            if (m.isEmpty()) chunkCrops.remove(ck);
            setDirty();
        }
    }
}
