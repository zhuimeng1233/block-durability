package top.dreamfall.blockdurability;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.BulletData;
import com.tacz.guns.resource.pojo.data.gun.ExplosionData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Optional;

/**
 * 监听 TaCZ 子弹命中事件（仅在 TaCZ 存在时注册，Forge 1.20.1）。
 * 1. 跳弹（白名单制，默认仅炼药锅）：满足掠射角、衰减后伤害 >= minDamage 且速度 >= minSpeedMps 时保活原子弹并镜面反射。
 * 2. 方块耐久与穿透：击碎破坏白名单方块后通过保活原子弹（取消事件 + 位置预回退 + 伤害与速度衰减）连续穿透后续方块。
 */
public class TaczHitHandler {

    private static final String NBT_PENETRATION_COUNT = "bd_penetration_count";
    private static final String NBT_RICOCHET_COUNT = "bd_ricochet_count";
    private static final String NBT_SHOT_DAMAGE_MULT = "bd_shot_damage_mult";
    private static final String NBT_PASSTHROUGH_COUNT = "bd_passthrough_count";
    private static final int SAFETY_MAX_PASSTHROUGH = 32;

    /** 极端配置下的防死循环硬熔断上限（正常 30% 衰减下远早于此值停止） */
    private static final int SAFETY_MAX_RICOCHETS = 32;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onAmmoHitBlock(AmmoHitBlockEvent event) {
        if (event.isCanceled()) return;

        Level level = event.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (event.getHitResult() == null || event.getState() == null) return;

        BlockPos pos = event.getHitResult().getBlockPos();
        BlockState state = event.getState();
        EntityKineticBullet bullet = event.getAmmo();
        Vec3 hitVec = event.getHitResult().getLocation();

        if (!BlockHPConfig.ENABLED.get()) {
            if (bullet != null && isSoftPassThroughBlock(state)) {
                tryPassThroughSoftBlock(event, bullet, pos, hitVec);
            }
            return;
        }

        // --- 1. 跳弹判定（优先于破坏白名单检查：允许非破坏白名单硬方块如炼药锅触发跳弹） ---
        if (bullet != null
                && BlockHPConfig.RICOCHET_ENABLED.get()
                && BlockHPManager.isRicochetBlock(state)) {
            if (tryRicochetBullet(serverLevel, event, bullet, pos, hitVec)) {
                return;
            }
        }

        // 不在破坏白名单 → 什么都不做，TACZ 原逻辑照常（同时天然终止穿透）
        if (!BlockHPManager.isBreakable(state)) {
            if (bullet != null && isSoftPassThroughBlock(state)) {
                tryPassThroughSoftBlock(event, bullet, pos, hitVec);
            }
            return;
        }

        // --- 2. 计算单发直接命中伤害 ---
        float damage;
        if (BlockHPConfig.USE_BULLET_DAMAGE.get() && bullet != null) {
            damage = bullet.getDamage(hitVec)
                    * BlockHPConfig.BULLET_DAMAGE_MULTIPLIER.get().floatValue();
        } else {
            damage = BlockHPConfig.DAMAGE_PER_HIT.get().floatValue();
        }
        if (!Float.isFinite(damage) || damage <= 0) return;

        // 在扣血前记录方块当前剩余 HP，用于计算击碎后的溢出伤害
        float hpBefore = BlockHPManager.getCurrentHP(level, pos, state);

        // --- 3. 造成伤害 ---
        Optional<Float> remaining = BlockHPManager.damageBlock(level, pos, state, damage);

        if (remaining.isEmpty()) {
            BlockDurability.LOGGER.debug("Block broken by bullet: {} at {} with dmg {}", state.getBlock(), pos, damage);
            BlockHPEventHandler.spawnBreakEffects(serverLevel, pos, state);

            // 尝试保活原子弹继续穿透后续方块
            if (bullet != null && BlockHPConfig.PENETRATION_ENABLED.get()) {
                tryKeepBulletAliveForPenetration(event, bullet, hitVec, damage, hpBefore);
            }
        } else if (remaining.get() > 0) {
            float maxHP = BlockHPManager.getMaxHP(state);
            float ratio = maxHP > 0 ? (1f - (remaining.get() / maxHP)) : 0f;
            BlockDurability.LOGGER.debug("Block hit: {} at {}, dealt dmg: {}, HP: {}/{}", state.getBlock(), pos, damage, remaining.get(), maxHP);
            BlockHPEventHandler.spawnHitEffects(serverLevel, pos, state, hitVec, ratio);
        }
    }

    /**
     * 尝试触发跳弹：仅对跳弹白名单中的方块生效，按掠射角、衰减后伤害与速度（m/s）判定。
     */
    private static boolean tryRicochetBullet(ServerLevel serverLevel,
                                             AmmoHitBlockEvent event,
                                             EntityKineticBullet bullet,
                                             BlockPos pos,
                                             Vec3 hitVec) {
        CompoundTag tag = bullet.getPersistentData();
        int ricochetCount = tag.getInt(NBT_RICOCHET_COUNT);
        if (ricochetCount >= SAFETY_MAX_RICOCHETS) return false;

        BulletInfo info = inspectBulletInfo(bullet);
        if (info.isExplosive()) return false;

        Vec3 vel = bullet.getDeltaMovement();
        double speedBlocksPerTick = vel.length();
        if (!Double.isFinite(speedBlocksPerTick) || speedBlocksPerTick < 1.0E-4) return false;

        Direction face = event.getHitResult().getDirection();
        Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        Vec3 dir = vel.scale(1.0 / speedBlocksPerTick);

        // 必须朝向表面飞行（dir · normal < 0）
        double dot = dir.dot(normal);
        if (dot >= -1.0E-4) return false;

        // 掠射角（子弹方向与墙面夹角）：sin(angle) = |dir · normal|
        double sinAngle = Mth.clamp(Math.abs(dot), 0.0, 1.0);
        double grazingAngleDeg = Math.toDegrees(Math.asin(sinAngle));
        double maxAngleDeg = BlockHPConfig.RICOCHET_MAX_ANGLE_DEGREES.get();
        if (grazingAngleDeg > maxAngleDeg) return false;

        // 计算衰减后的速度（m/s = blocks/tick * 20）与伤害
        double velRetention = BlockHPConfig.RICOCHET_VELOCITY_RETENTION.get();
        double nextSpeedBlocksPerTick = speedBlocksPerTick * velRetention;
        double nextSpeedMps = nextSpeedBlocksPerTick * 20.0;
        if (nextSpeedMps < BlockHPConfig.RICOCHET_MIN_SPEED_MPS.get()) return false;

        float damageRetention = BlockHPConfig.RICOCHET_DAMAGE_RETENTION.get().floatValue();
        float currentEntityDamage = bullet.getDamage(hitVec);
        float nextDamage = currentEntityDamage * damageRetention;
        if (!Float.isFinite(nextDamage) || nextDamage < BlockHPConfig.RICOCHET_MIN_DAMAGE.get().floatValue()) {
            return false;
        }

        // 镜面反射：r = d - 2(d · n)n
        Vec3 reflectedDir = dir.subtract(normal.scale(2.0 * dot)).normalize();

        // 叠加轻微随机散射（同时保证反射方向仍指向墙外）
        double spreadDeg = BlockHPConfig.RICOCHET_SPREAD_DEGREES.get();
        if (spreadDeg > 0.0) {
            double spreadRad = Math.toRadians(spreadDeg);
            double rx = (serverLevel.random.nextDouble() * 2.0 - 1.0) * spreadRad;
            double ry = (serverLevel.random.nextDouble() * 2.0 - 1.0) * spreadRad;
            double rz = (serverLevel.random.nextDouble() * 2.0 - 1.0) * spreadRad;
            Vec3 scattered = reflectedDir.add(rx, ry, rz);
            if (scattered.lengthSqr() > 1.0E-6) {
                Vec3 candidate = scattered.normalize();
                if (candidate.dot(normal) > 0.05) {
                    reflectedDir = candidate;
                }
            }
        }

        Vec3 nextVel = reflectedDir.scale(nextSpeedBlocksPerTick);

        // TaCZ 内部已将 damageModifier 设为 1/bulletCount，shotDamageMultiplier 初始值为 1.0f
        float prevMult = tag.contains(NBT_SHOT_DAMAGE_MULT)
                ? tag.getFloat(NBT_SHOT_DAMAGE_MULT)
                : 1.0f;
        float newMult = prevMult * damageRetention;
        if (!Float.isFinite(newMult) || newMult <= 0.001f) return false;

        // 推离墙面 0.05 格后再预回退 nextVel，使本 tick 结束时子弹稳稳弹离表面
        Vec3 resumePos = hitVec.add(normal.scale(0.05));
        bullet.setShotDamageMultiplier(newMult);
        bullet.setDeltaMovement(nextVel);
        bullet.setPos(resumePos.subtract(nextVel));
        if (bullet.tickCount > 0) {
            bullet.tickCount--;
        }

        tag.putInt(NBT_RICOCHET_COUNT, ricochetCount + 1);
        tag.putFloat(NBT_SHOT_DAMAGE_MULT, newMult);

        event.setCanceled(true);
        BlockHPEventHandler.spawnRicochetEffects(serverLevel, pos, hitVec);

        BlockDurability.LOGGER.debug(
                "Bullet ricocheted #{}: angle={} deg, nextDmg={}, nextSpeed={} m/s",
                ricochetCount + 1, String.format("%.1f", grazingAngleDeg), nextDamage, String.format("%.1f", nextSpeedMps)
        );
        return true;
    }

    /**
     * 通过取消 AmmoHitBlockEvent 保活原子弹，使其在不销毁的前提下衰减伤害与速度并继续飞行。
     */
    private static void tryKeepBulletAliveForPenetration(AmmoHitBlockEvent event,
                                                         EntityKineticBullet bullet,
                                                         Vec3 hitVec,
                                                         float dealtBlockDamage,
                                                         float blockHpBefore) {
        CompoundTag tag = bullet.getPersistentData();
        int penetratedCount = tag.getInt(NBT_PENETRATION_COUNT);
        int maxBlocks = BlockHPConfig.PENETRATION_MAX_BLOCKS.get();
        if (penetratedCount >= maxBlocks) return;

        float damageRetention = BlockHPConfig.PENETRATION_DAMAGE_RETENTION.get().floatValue();
        float minOverflow = BlockHPConfig.PENETRATION_MIN_OVERFLOW_DAMAGE.get().floatValue();
        float overflowBlockDamage = (dealtBlockDamage - blockHpBefore) * damageRetention;
        if (!Float.isFinite(overflowBlockDamage) || overflowBlockDamage < minOverflow) return;

        BulletInfo info = inspectBulletInfo(bullet);
        if (info.isExplosive()) return;
        if (info.bulletAmount() > 1 && !BlockHPConfig.PENETRATION_ALLOW_SHOTGUN.get()) return;

        Vec3 vel = bullet.getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-6) return;

        float prevMult = tag.contains(NBT_SHOT_DAMAGE_MULT)
                ? tag.getFloat(NBT_SHOT_DAMAGE_MULT)
                : 1.0f;
        float ratio = Mth.clamp(overflowBlockDamage / dealtBlockDamage, 0.0f, 1.0f);
        float newMult = prevMult * ratio;
        if (!Float.isFinite(newMult) || newMult <= 0.001f) return;

        double velRetention = BlockHPConfig.PENETRATION_VELOCITY_RETENTION.get();
        Vec3 nextVel = vel.scale(velRetention);
        if (nextVel.lengthSqr() < 1.0E-6) return;

        Vec3 dir = vel.normalize();
        Vec3 resumePos = hitVec.add(dir.scale(0.01));

        bullet.setShotDamageMultiplier(newMult);
        bullet.setDeltaMovement(nextVel);
        bullet.setPos(resumePos.subtract(nextVel));
        // 补偿穿透该方块消耗的 1 tick，防止 TaCZ 短寿命子弹（如 0.75s~0.8s）在伤害耗尽前被提前回收
        if (bullet.tickCount > 0) {
            bullet.tickCount--;
        }

        tag.putInt(NBT_PENETRATION_COUNT, penetratedCount + 1);
        tag.putFloat(NBT_SHOT_DAMAGE_MULT, newMult);

        event.setCanceled(true);

        BlockDurability.LOGGER.debug(
                "Bullet kept alive for penetration #{}: overflowDmg={}, mult={} -> {}",
                penetratedCount + 1, overflowBlockDamage, prevMult, newMult
        );
    }

    /**
     * 原版 TaCZ 在 bullet_ignore 中默认忽略的方块（栅栏、栅栏门、树叶）。
     * 当它们处于破坏白名单时可被击碎；不在白名单（或模组关闭）时自动无损穿行，还原 TaCZ 原版手感。
     */
    private static boolean isSoftPassThroughBlock(BlockState state) {
        return state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FENCES)
                || state.is(BlockTags.FENCE_GATES);
    }

    /**
     * 零掉伤、零减速穿行未在白名单中的树叶/栅栏/栅栏门：
     * 通过射线与方块 1x1x1 AABB 求出口距离，将子弹直接移出背面 0.02 格并取消命中事件。
     */
    private static void tryPassThroughSoftBlock(AmmoHitBlockEvent event,
                                                EntityKineticBullet bullet,
                                                BlockPos pos,
                                                Vec3 hitVec) {
        CompoundTag tag = bullet.getPersistentData();
        int passCount = tag.getInt(NBT_PASSTHROUGH_COUNT);
        if (passCount >= SAFETY_MAX_PASSTHROUGH) return;

        Vec3 vel = bullet.getDeltaMovement();
        double speed = vel.length();
        if (!Double.isFinite(speed) || speed < 1.0E-4) return;

        Vec3 dir = vel.scale(1.0 / speed);
        double tx = dir.x > 1.0E-6 ? (pos.getX() + 1.0 - hitVec.x) / dir.x
                  : (dir.x < -1.0E-6 ? (pos.getX() - hitVec.x) / dir.x : Double.POSITIVE_INFINITY);
        double ty = dir.y > 1.0E-6 ? (pos.getY() + 1.0 - hitVec.y) / dir.y
                  : (dir.y < -1.0E-6 ? (pos.getY() - hitVec.y) / dir.y : Double.POSITIVE_INFINITY);
        double tz = dir.z > 1.0E-6 ? (pos.getZ() + 1.0 - hitVec.z) / dir.z
                  : (dir.z < -1.0E-6 ? (pos.getZ() - hitVec.z) / dir.z : Double.POSITIVE_INFINITY);

        double tExit = Math.min(tx, Math.min(ty, tz));
        if (!Double.isFinite(tExit) || tExit < 0.0) {
            tExit = 0.05;
        }
        tExit = Mth.clamp(tExit, 0.02, 1.80);

        Vec3 resumePos = hitVec.add(dir.scale(tExit + 0.02));
        bullet.setPos(resumePos.subtract(vel));
        if (bullet.tickCount > 0) {
            bullet.tickCount--;
        }
        tag.putInt(NBT_PASSTHROUGH_COUNT, passCount + 1);
        event.setCanceled(true);
    }

    private record BulletInfo(boolean isExplosive, int bulletAmount) {}

    private static BulletInfo inspectBulletInfo(EntityKineticBullet bullet) {
        ResourceLocation gunId = bullet.getGunId();
        if (gunId != null) {
            Optional<CommonGunIndex> gunIndexOpt = TimelessAPI.getCommonGunIndex(gunId);
            if (gunIndexOpt.isPresent()) {
                BulletData bulletData = gunIndexOpt.get().getBulletData();
                if (bulletData != null) {
                    ExplosionData explosionData = bulletData.getExplosionData();
                    boolean explosive = explosionData != null && explosionData.isExplode();
                    int amount = Math.max(1, bulletData.getBulletAmount());
                    return new BulletInfo(explosive, amount);
                }
            }
        }
        return new BulletInfo(false, 1);
    }
}
