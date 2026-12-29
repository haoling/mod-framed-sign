package com.github.haoling.framedsign;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** 壁に掛かった看板。置き方と壊れ方は絵画と同じ。 */
public final class SignEntity extends HangingEntity {
    private static final EntityDataAccessor<CompoundTag> DATA_DOC = SynchedEntityData.defineId(SignEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** 大きさを変えると基準の位置が動くことがあるので、位置も同期する。 */
    private static final EntityDataAccessor<BlockPos> DATA_ANCHOR = SynchedEntityData.defineId(SignEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final double DEPTH = 1 / 16.0;

    private SignDoc doc = SignDoc.EMPTY;

    public SignEntity(EntityType<? extends SignEntity> type, Level level) {
        super(type, level);
    }

    public SignEntity(Level level, BlockPos pos, Direction direction, SignDoc doc) {
        super(FramedSign.ENTITY.get(), level, pos);
        this.doc = doc;
        entityData.set(DATA_DOC, doc.save());
        entityData.set(DATA_ANCHOR, pos);
        setDirection(direction);
    }

    public SignDoc doc() {
        return doc;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_DOC, new CompoundTag());
        builder.define(DATA_ANCHOR, BlockPos.ZERO);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!level().isClientSide) {
            return;
        }
        if (DATA_DOC.equals(key)) {
            doc = SignDoc.load(entityData.get(DATA_DOC));
        } else if (DATA_ANCHOR.equals(key)) {
            pos = entityData.get(DATA_ANCHOR);
        }
        if (pos != null) {
            recalculateBoundingBox();
        }
    }

    private void put(SignDoc newDoc, BlockPos newPos) {
        doc = newDoc;
        pos = newPos;
        recalculateBoundingBox();
    }

    /** 今の場所の近くで newDoc の大きさが収まる位置を探して移る。どこにも収まらなければ何も変えずに false。 */
    public boolean fit(SignDoc newDoc) {
        SignDoc oldDoc = doc;
        BlockPos oldPos = pos;
        Direction right = direction.getCounterClockWise();
        int reachX = newDoc.width() / 2;
        int reachY = newDoc.height() / 2;
        for (int distance = 0; distance <= reachX + reachY; distance++) {
            for (int dx = -reachX; dx <= reachX; dx++) {
                for (int dy = -reachY; dy <= reachY; dy++) {
                    if (Math.abs(dx) + Math.abs(dy) != distance) {
                        continue;
                    }
                    put(newDoc, oldPos.relative(right, dx).above(dy));
                    if (survives()) {
                        entityData.set(DATA_ANCHOR, pos);
                        entityData.set(DATA_DOC, newDoc.save());
                        return true;
                    }
                }
            }
        }
        put(oldDoc, oldPos);
        return false;
    }

    /** 中身を差し替える。大きさが変わって置けないときは、大きさだけ元のままにして false を返す。 */
    public boolean edit(SignDoc newDoc) {
        boolean sameSize = newDoc.width() == doc.width() && newDoc.height() == doc.height();
        if (!sameSize && fit(newDoc)) {
            return true;
        }
        doc = newDoc.withSize(doc.width(), doc.height());
        entityData.set(DATA_DOC, doc.save());
        return sameSize;
    }

    @Override
    protected AABB calculateBoundingBox(BlockPos pos, Direction direction) {
        int w = doc.width();
        int h = doc.height();
        Vec3 center = Vec3.atCenterOf(pos).relative(direction, -0.5 + DEPTH / 2)
                .relative(direction.getCounterClockWise(), w % 2 == 0 ? 0.5 : 0).add(0, h % 2 == 0 ? 0.5 : 0, 0);
        boolean alongX = direction.getAxis() == Direction.Axis.Z;
        return AABB.ofSize(center, alongX ? w : DEPTH, h, alongX ? DEPTH : w);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide) {
            com.github.haoling.framedsign.client.SignClient.openEditor(this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        tag.put("sign", doc.save());
        tag.putByte("facing", (byte) direction.get2DDataValue());
        super.addAdditionalSaveData(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        doc = SignDoc.load(tag.getCompound("sign"));
        entityData.set(DATA_DOC, doc.save());
        direction = Direction.from2DDataValue(tag.getByte("facing"));
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_ANCHOR, pos);
        setDirection(direction);
    }

    @Override
    public void dropItem(@Nullable Entity breaker) {
        if (level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
            playSound(SoundEvents.PAINTING_BREAK, 1, 1);
            if (!(breaker instanceof Player player && player.hasInfiniteMaterials())) {
                spawnAtLocation(SignItem.of(doc));
            }
        }
    }

    @Override
    public void playPlacementSound() {
        playSound(SoundEvents.PAINTING_PLACE, 1, 1);
    }

    @Override
    public ItemStack getPickResult() {
        return SignItem.of(doc);
    }

    // 以下は絵画と同じ。中心ではなく基準のブロックの位置で同期する
    @Override
    public void moveTo(double x, double y, double z, float yRot, float xRot) {
        setPos(x, y, z);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        setPos(x, y, z);
    }

    @Override
    public Vec3 trackingPosition() {
        return Vec3.atLowerCornerOf(pos);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity entity) {
        return new ClientboundAddEntityPacket(this, direction.get3DDataValue(), getPos());
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        setDirection(Direction.from3DDataValue(packet.getData()));
    }
}
