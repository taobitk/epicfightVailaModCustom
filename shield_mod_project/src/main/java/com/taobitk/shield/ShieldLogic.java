package com.taobitk.shield;

public class ShieldLogic {

    public static final int SHIELD_IFRAME_TICKS = 8; // 0.4 giây bất tử cho khiên (8 ticks)

    public static class ShieldResult {
        public final boolean canceled;        // Có hủy đòn đánh để bảo vệ máu không
        public final double newShield;        // Lượng khiên mới sau khi trừ
        public final int newIframe;           // Số tick iframe mới
        public final float newLastDamage;     // Đỉnh sát thương mới của chu kỳ
        public final float effectiveDamage;   // Sát thương thực tế trừ vào khiên
        public final float leftoverDamage;    // Sát thương dư thừa tràn vào máu khi vỡ khiên
        public final boolean shieldBroken;     // Khiên có bị vỡ trong đòn này không
        public final boolean ignoredByIframe; // Đòn đánh có bị miễn nhiễm hoàn toàn do iframe không

        public ShieldResult(boolean canceled, double newShield, int newIframe, float newLastDamage,
                            float effectiveDamage, float leftoverDamage, boolean shieldBroken, boolean ignoredByIframe) {
            this.canceled = canceled;
            this.newShield = newShield;
            this.newIframe = newIframe;
            this.newLastDamage = newLastDamage;
            this.effectiveDamage = effectiveDamage;
            this.leftoverDamage = leftoverDamage;
            this.shieldBroken = shieldBroken;
            this.ignoredByIframe = ignoredByIframe;
        }
    }

    /**
     * Xử lý sát thương vào Khiên Ảo độc lập với máu gốc.
     * 
     * @param currentShield   Lượng khiên hiện tại
     * @param currentIframe   Số tick bất tử khiên còn lại
     * @param lastDamage      Sát thương cao nhất đã ghi nhận trong chu kỳ iframe hiện tại
     * @param incomingDamage  Sát thương của đòn đánh mới tới
     * @return ShieldResult   Kết quả tính toán chi tiết
     */
    public static ShieldResult processDamage(double currentShield, int currentIframe, float lastDamage, float incomingDamage) {
        if (currentShield <= 0.0 || incomingDamage <= 0.0f) {
            // Không có khiên hoặc sát thương <= 0, không xử lý
            return new ShieldResult(false, currentShield, currentIframe, lastDamage, 0.0f, incomingDamage, false, false);
        }

        // ─── TRƯỜNG HỢP 1: Đang trong thời gian bất tử (I-Frames) ───
        if (currentIframe > 0) {
            if (incomingDamage <= lastDamage) {
                // Đòn mới yếu hơn hoặc bằng đòn lớn nhất đợt này (vd: nhịp tiếp theo của Lava)
                // -> Miễn nhiễm 100%, không mất thêm bất kỳ giọt khiên nào!
                return new ShieldResult(true, currentShield, currentIframe, lastDamage, 0.0f, 0.0f, false, true);
            } else {
                // Đòn mới MẠNH HƠN đòn trước trong cùng đợt (vd: đang ngâm Lava 4.0 thì bị Creeper nổ 14.0)
                // -> Chỉ trừ phần chênh lệch (14.0 - 4.0 = 10.0)
                float delta = incomingDamage - lastDamage;
                float updatedLastDamage = incomingDamage;

                if (currentShield >= delta) {
                    double remainingShield = currentShield - delta;
                    return new ShieldResult(true, remainingShield, currentIframe, updatedLastDamage, delta, 0.0f, false, false);
                } else {
                    // Khiên không đủ gánh phần chênh lệch -> Vỡ khiên!
                    float leftover = delta - (float) currentShield;
                    return new ShieldResult(false, 0.0, 0, updatedLastDamage, (float) currentShield, leftover, true, false);
                }
            }
        }

        // ─── TRƯỜNG HỢP 2: Hết thời gian bất tử (Bắt đầu chu kỳ mới) ───
        if (currentShield >= incomingDamage) {
            // Khiên gánh trọn vẹn đòn đánh -> Kích hoạt chu kỳ bất tử 20 ticks
            double remainingShield = currentShield - incomingDamage;
            return new ShieldResult(true, remainingShield, SHIELD_IFRAME_TICKS, incomingDamage, incomingDamage, 0.0f, false, false);
        } else {
            // Khiên không đủ đỡ ngay đòn đầu -> Vỡ khiên
            float leftover = incomingDamage - (float) currentShield;
            return new ShieldResult(false, 0.0, 0, 0.0f, (float) currentShield, leftover, true, false);
        }
    }

    /**
     * Hệ số hồi giáp ảo mặc định (0.5 = nerf 50% cho người chơi thường ngoài nhánh Khiên).
     */
    public static final double DEFAULT_REGEN_MULTIPLIER = 0.5;
    public static final String ORIGIN_SHIELD_TAG = "origin_shield";
    public static final double SHIELD_ORIGIN_REGEN_MULTIPLIER = 2.0;
    public static final double SHIELD_ORIGIN_DAMAGE_REDUCTION = 0.20; // Miễn 20% sát thương vào khiên ảo (trần cứng)

    /**
     * Xử lý sát thương vào Khiên Ảo theo nhánh Origin.
     * Nhánh Hộ Khiên (origin_shield) giảm cố định 20% sát thương tác động lên khiên ảo.
     */
    public static ShieldResult processDamage(double currentShield, int currentIframe, float lastDamage,
                                             float incomingDamage, boolean hasShieldOrigin) {
        if (currentShield <= 0.0 || incomingDamage <= 0.0f) {
            return processDamage(currentShield, currentIframe, lastDamage, incomingDamage);
        }
        float adjusted = hasShieldOrigin
                ? (incomingDamage * (float) (1.0 - SHIELD_ORIGIN_DAMAGE_REDUCTION))
                : incomingDamage;
        return processDamage(currentShield, currentIframe, lastDamage, adjusted);
    }

    /**
     * Tính tốc độ hồi phục khiên mỗi giây:
     * Tốc độ hồi = ((Máu * 15%) + (Điểm Giáp * 5%) + (Độ Cứng Giáp * 5%)) * DEFAULT_REGEN_MULTIPLIER
     */
    public static double calculateRegenPerSecond(double maxHp, double armor, double toughness) {
        return ((maxHp * 0.15) + (armor * 0.05) + (toughness * 0.05)) * DEFAULT_REGEN_MULTIPLIER;
    }

    /**
     * Tính tốc độ hồi phục khiên mỗi giây theo nhánh Origin.
     */
    public static double calculateRegenPerSecond(double maxHp, double armor, double toughness, boolean hasShieldOrigin) {
        double bonus = hasShieldOrigin ? SHIELD_ORIGIN_REGEN_MULTIPLIER : 1.0;
        return calculateRegenPerSecond(maxHp, armor, toughness) * bonus;
    }

    /**
     * Tính lượng khiên hồi phục mỗi bước (10 FPS smooth regen = mỗi 2 ticks = 10 lần/giây)
     */
    public static double calculateRegenPerStep(double maxHp, double armor, double toughness) {
        return calculateRegenPerSecond(maxHp, armor, toughness) / 10.0;
    }
}
