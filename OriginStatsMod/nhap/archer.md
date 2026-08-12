# 🏹 THÔNG SỐ CHI TIẾT HỆ CUNG (ARCHER) - ORIGIN STATS MOD

Tài liệu chi tiết toàn bộ chỉ số, cấu hình JSON và logic mã nguồn Java cho **Hệ Cung (Archer)** và các nhánh tiến hóa Cấp 2 (**Tier 2 Evolutions**).

---

## 📜 I. LỚP CƠ BẢN: XẠ THỦ (ARCHER)

Lớp nhân vật gốc khi mới bắt đầu hành trình.

### 📊 Chỉ Số Cơ Bản (Tab 0: CHỈ SỐ)
| ID Stat | Tên Hiển Thị | Thuộc Tính (Attribute) | Chỉ Số / Cấp | Cấp Tối Đa | Icon |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `projectile_damage` | Sát Thương Cung | `projectile_damage:generic` | +1.0 Dmg | 10 Cấp (Max +10 Dmg) | `minecraft:bow` |

---

## 🏹 II. NHÁNH TIẾN HÓA 1: XẠ THỦ BÃO TIỄN (`tier2_marksman`)

Nhánh tiến hóa thuần **Sát Thương Vật Lý & Tốc Độ Thần Tốc**.

### 📋 Điều Kiện Tiến Hóa (Tab 1: TIẾN HÓA)
* **Yêu cầu Stat**: Max cấp `projectile_damage` (Sát Thương Cung cơ bản).
* **Vật phẩm yêu cầu**: 64 Mũi tên (`minecraft:arrow`).

### 📊 Chỉ Số Nâng Cấp Chuyên Sâu (`stats.json`)
| ID Stat | Tên Hiển Thị | Thuộc Tính | Chỉ Số / Cấp | Cấp Max | Tổng Max | Icon |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `marksman_proj_dmg` | Sát Thương Cung Cao Cấp | `projectile_damage:generic` | +1.0 Dmg | 25 Cấp | **+25 Dmg** | `minecraft:bow` |
| `marksman_speed` | Tốc Độ Di Chuyển | `generic.movement_speed` | +0.01 Speed | 5 Cấp | **+0.05 Speed** | `minecraft:feather` |
| `marksman_attack_speed` | Tốc Độ Bắn Cung | `generic.attack_speed` | +0.03 Atk Speed | 10 Cấp | **+0.3 Atk Speed** | `minecraft:arrow` |
| `marksman_stamina` | Thể Lực & Hồi Thể Lực | `epicfight:staminar` & `epicfight:stamina_regen` | +2.0 Stamina & +0.2 Regen | 10 Cấp | **+20 Stamina & +2.0 Regen** | `minecraft:sugar` |

### ⚙️ Logic Mã Nguồn (Java)
* Tốc độ xả tên bão tiễn thần tốc (+0.3 Attack Speed).
* 🏹 **Nội Tại Vô Hạn Tiễn (Infinite Arrows)**: Cho phép kéo và bắn cung tự do mà **KHÔNG CẦN** bất kỳ mũi tên nào trong túi đồ!
* Di chuyển nhanh nhẹn, giữ khoảng cách tuyệt vời với đối thủ.

---

## 🔮 III. NHÁNH TIẾN HÓA 2: XẠ THỦ NGUYÊN TỐ (`tier2_elemental_archer`)

Nhánh tiến hóa **Phép Thuật Tên Bắn Nguyên Tố, Kỹ Năng Kích Hoạt & Cân Bằng Mana**.

### 📋 Điều Kiện Tiến Hóa (Tab 1: TIẾN HÓA)
* **Yêu cầu Stat**: Max cấp `projectile_damage` (10 Cấp).
* **Vật phẩm yêu cầu**: 16 Bột Quỷ Lửa (`minecraft:blaze_powder`).

### 📊 Chỉ Số Nâng Cấp Chuyên Sâu (`stats.json`)
| ID Stat | Tên Hiển Thị | Thuộc Tính | Chỉ Số / Cấp | Cấp Max | Tổng Max | Icon |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `magic_max_mana` | Tăng Mana Tối Đa (+20/Cấp) | `none` | +20.0 Mana | 20 Cấp | **400 Mana Max** | `minecraft:lapis_lazuli` |
| `magic_mana_regen` | Tốc Độ Hồi Mana (+0.8/s) | `none` | +0.8 Mana/s | 10 Cấp | **+10.0 Mana/s Max** | `minecraft:blaze_powder` |
| `magic_fire` | Hỏa Tiễn (Đốt 1-5 Dame/s trong 10s) | `none` | +1 Cấp Đốt | 10 Cấp | **5 Dame/s trong 10s** | `minecraft:fire_charge` |
| `magic_frost` | Băng Tiễn (Làm Chậm & Hồi Phục 5s-30s) | `none` | +2.5s Hồi Phục | 10 Cấp | **Hồi Phục 30s** | `minecraft:ice` |
| `magic_lightning` | Lôi Tiễn (Sát Thương Sét 5-25 Dame) | `none` | +2.0 Dmg Sét | 10 Cấp | **25 Damage Sét** | `minecraft:lightning_rod` |

---

### 🏹 1. TÍNH NĂNG MẶC ĐỊNH: TIỄN VÔ HẠN (INFINITE ARROWS)
* Kích hoạt tự động cho tất cả Cung Vanilla và Cung Animation Epic Fight (`p1nero_bow`).
* Người chơi có thể bắn cung tự do mà **KHÔNG CẦN** mũi tên trong rương đồ.
* Khóa không cho nhặt lại tên (`DISALLOWED`) để chống duplicate tên ra đất.

---

### 🎯 2. BA HỆ THỐNG MŨI TÊN NGUYÊN TỐ (ELEMENTAL ARROWS)

Tùy chỉnh tỷ lệ nạp đạn nguyên tố tại GUI Tab 2 `[ NGUYÊN TỐ ]`:

1. 🧊 **Hệ Băng Sương (FROST)**
   * **Hiệu ứng Kẻ Địch**: Gán hiệu ứng Làm Chậm (`Slowness`).
   * **Hiệu ứng Người Chơi**: Buff cho bản thân người chơi hiệu ứng Hồi Phục (`Regeneration I`) trong $X$ giây (Phụ thuộc cấp độ: từ **5 đến 30 giây**).

2. 🔥 **Hệ Ma Hỏa (FIRE)**
   * **Hiệu ứng Kẻ Địch**: Đốt Ma Hỏa thiêu rụi theo thời gian (`FIRE_DOT` từ Kiếm Ma Thuật).
   * **Chỉ số Sát Thương**: Đốt từ **1 đến 5 Dame / giây** liên tục trong **10 giây** (Phụ thuộc cấp độ, Max 10 Cấp).

3. ⚡ **Hệ Lôi / Sét (LIGHTNING)**
   * **Hiệu ứng Kẻ Địch**: Triệu hồi Cột Sét ảo giội thẳng đầu (`VisualOnly LightningBolt`).
   * **Chỉ số Sát Thương**: Gây trực tiếp từ **5 đến 25 Damage Sét** lập tức (Phụ thuộc cấp độ: 10 Cấp).

---

### 🔮 3. KỸ NĂNG CHỦ ĐỘNG ĐẶC BIỆT (ACTIVE SKILLS - PHÍM Z & X)

* 💖 **Phím Z: Hồi Máu Siêu Cấp (Healing Surge)**
  * **Chi phí Mana**: **50 Mana**.
  * **Tác dụng**: Nhận ngay **10 Máu (5 Tim)** trực tiếp + Buff hiệu ứng **`Regeneration II`** kéo dài **20 giây**.

* 🛡️ **Phím X: Giáp Ảo Bảo Vệ (Absorption Barrier)**
  * **Chi phí Mana**: **50 Mana**.
  * **Tác dụng**: Nhận ngay **10 Tim Vàng (20 Absorption HP / Absorption V)** lập tức khi kích hoạt.

---

### 🛠️ Logic Mã Nguồn Java (`ElementalArrowHandler.java` & `UseActiveMagicSkillPacket.java`)

```java
// 1. Phím Z: Hồi Máu (50 Mana)
if (msg.slotIndex == 1 && mana.consumeMana(50.0f)) {
    player.heal(10.0f); // 10 HP
    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20 * 20, 1)); // Regen II 20s
}

// 2. Phím X: Giáp Ảo (50 Mana)
if (msg.slotIndex == 2 && mana.consumeMana(50.0f)) {
    player.setAbsorptionAmount(player.getAbsorptionAmount() + 20.0f); // 10 Tim Vàng
}

// 3. Xử lý 3 Hệ Mũi Tên khi Trúng Đích
if ("FROST".equalsIgnoreCase(type)) {
    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (5 + frostLvl * 2.5f) * 20, 0));
} else if ("FIRE".equalsIgnoreCase(type)) {
    target.addEffect(new MobEffectInstance(ModEffects.FIRE_DOT.get(), 10 * 20, fireLvl - 1));
} else if ("LIGHTNING".equalsIgnoreCase(type)) {
    float lightningDmg = 5.0f + (lightningLvl * 2.0f);
    target.hurt(player.damageSources().magic(), lightningDmg);
}
```

---

*Tài liệu được khởi tạo tự động bởi Antigravity AI.*
