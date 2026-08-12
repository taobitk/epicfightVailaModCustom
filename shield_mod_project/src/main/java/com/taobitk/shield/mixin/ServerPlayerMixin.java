package com.taobitk.shield.mixin;

import com.taobitk.shield.network.ShieldNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @Shadow
    protected float lastHurt;

    // Biến lưu tick nhận sát thương gần nhất (0ms CPU, lưu trong RAM)
    private int lastHurtTick = -100;

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void onHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;

        // ─── Bỏ qua nếu người chơi đã chết (tránh death loop) ─────────────────────
        if (player.isDeadOrDying())
            return;

        // ─── Lấy KubeJS persistent data ───────────────────────────────────────────
        CompoundTag pData;
        try {
            pData = ((dev.latvian.mods.kubejs.core.WithPersistentData) player).kjs$getPersistentData();
        } catch (Throwable t) {
            pData = player.getPersistentData();
        }

        // ─── Bypass flag: tránh vòng lặp đệ quy khi tự gọi hurt() bên dưới ──────
        if (pData.getBoolean("shieldBypass")) {
            pData.putBoolean("shieldBypass", false);
            return;
        }

        // ─── Nhường cho EpicFight xử lý nếu đang Parry/Guard ─────────────────────
        try {
            if (com.taobitk.shield.ShieldModCompat.isGuarding(player))
                return;
        } catch (Throwable t) {
            if (player.isBlocking())
                return;
        }

        // ═══════════════════════════════════════════════════════════════════════════
        // CƠ CHẾ BẤT TỬ 1 GIÂY (20 TICKS) CHUẨN RAM 0MS CHO MỌI NGUỒN SÁT THƯƠNG
        // ═══════════════════════════════════════════════════════════════════════════
        boolean isBypassingInvul = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        float effectiveDamage = amount;
        int currentTick = player.tickCount;
        int ticksPassed = currentTick - this.lastHurtTick;

        if (ticksPassed < 20 && !isBypassingInvul) {
            // Đang trong cửa sổ bất tử 1 giây (20 ticks):
            if (amount <= this.lastHurt) {
                // Sát thương mới nhỏ hơn hoặc bằng đòn đánh vừa nhận trong 1s -> Triệt tiêu
                // 100%
                cir.setReturnValue(false);
                return;
            }
            // Sát thương mới LỚN HƠN đòn cũ trong 1s -> Chỉ tính phần chênh lệch (amount -
            // lastHurt)
            effectiveDamage = amount - this.lastHurt;
        }

        // ═══════════════════════════════════════════════════════════════════════════
        // TRỪ VÀO GIÁP ẢO (SHIELD) TRƯỚC BẰNG SÁT THƯƠNG THÔ (RAW DAMAGE)
        // ═══════════════════════════════════════════════════════════════════════════
        double shieldCurrent = pData.getDouble("shieldCurrent");

        if (shieldCurrent > 0.0) {
            ServerLevel world = player.serverLevel();

            if (shieldCurrent >= effectiveDamage) {
                // Giáp ảo đủ sức gánh toàn bộ đòn đánh thô (hoặc phần chênh lệch)
                shieldCurrent -= effectiveDamage;
                pData.putDouble("shieldCurrent", shieldCurrent);

                // Cập nhật lastHurtTick & lastHurt & invulnerableTime chuẩn 1s
                if (!isBypassingInvul) {
                    this.lastHurtTick = currentTick;
                    this.lastHurt = amount;
                    player.invulnerableTime = 20;
                }

                // Bắn gói tin đồng bộ 0ms lập tức về Client
                ShieldNetwork.syncToPlayer(player, shieldCurrent, pData.getDouble("shieldMax"));

                // Hiệu ứng đỡ đòn (particles + âm thanh)
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        6, 0.3, 0.5, 0.3, 0.05);
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.PLAYERS, 0.5f, 1.4f);

                // Triệt tiêu hoàn toàn sát thương ngay từ HEAD (không chớp đỏ, không giật
                // camera)
                cir.setReturnValue(false);
                return;
            } else {
                // Giáp ảo bị vỡ, tính phần sát thương thô còn dư
                float leftover = (float) (effectiveDamage - shieldCurrent);
                pData.putDouble("shieldCurrent", 0.0);

                if (!isBypassingInvul) {
                    this.lastHurtTick = currentTick;
                }

                // Bắn gói tin đồng bộ 0ms báo vỡ giáp về Client
                ShieldNetwork.syncToPlayer(player, 0.0, pData.getDouble("shieldMax"));

                // Hiệu ứng vỡ giáp (particles + âm thanh)
                world.sendParticles(ParticleTypes.CRIT,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        20, 0.5, 0.5, 0.5, 0.1);
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 0.8f);

                // Kích hoạt cuộc gọi đệ quy thông qua bypass flag với sát thương thô còn dư
                pData.putBoolean("shieldBypass", true);
                player.hurt(source, leftover);

                // Hủy cuộc gọi hiện tại để tránh việc tính toán trùng lặp
                cir.setReturnValue(false);
                return;
            }
        }
    }
}
