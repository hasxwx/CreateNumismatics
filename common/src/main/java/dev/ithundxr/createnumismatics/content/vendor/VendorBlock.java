package dev.ithundxr.createnumismatics.content.vendor;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.ithundxr.createnumismatics.base.block.NotifyFailedBreak;
import dev.ithundxr.createnumismatics.content.backend.TrustedBlock;
import dev.ithundxr.createnumismatics.registry.NumismaticsBlockEntities;
import dev.ithundxr.createnumismatics.util.Utils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class VendorBlock extends Block implements IBE<VendorBlockEntity>, TrustedBlock, IWrenchable, NotifyFailedBreak {
    VoxelShape voxelShape = Shapes.or(
        Block.box(0, 0, 0, 16, 8, 16),
        Block.box(1, 8, 1, 15, 18, 15)
    );
    public static final DirectionProperty HORIZONTAL_FACING = BlockStateProperties.HORIZONTAL_FACING;
    public final boolean isCreativeVendor;

    public VendorBlock(Properties properties, boolean isCreativeVendor) {
        super(properties);
        this.isCreativeVendor = isCreativeVendor;
        this.registerDefaultState(defaultBlockState()
                .setValue(HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public @NotNull BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override
    public @NotNull BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(HORIZONTAL_FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING);
    }

    @Override
    public Class<VendorBlockEntity> getBlockEntityClass() {
        return VendorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends VendorBlockEntity> getBlockEntityType() {
        return NumismaticsBlockEntities.VENDOR.get();
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state, @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof VendorBlockEntity vendorBlockEntity) {
            vendorBlockEntity.owner = player.getUUID();
        }
    }

    @Override
    public void notifyFailedBreak(LevelAccessor level, BlockPos pos, BlockState state, Player player) {
        if (level.getBlockEntity(pos) instanceof VendorBlockEntity vendorBlockEntity) {
            vendorBlockEntity.notifyDelayedDataSync();
        }
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity instanceof VendorBlockEntity vbe) {
                vbe.dropContents(level, pos);

                level.updateNeighbourForOutputSignal(pos, this);
            }
        }

        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (!isTrusted(context.getPlayer(), context.getLevel(), context.getClickedPos()))
            return InteractionResult.FAIL;
        return IWrenchable.super.onSneakWrenched(state, context);
    }

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        // Shift + right-click is always a bulk transaction (sell everything / buy a full stack), for everyone.
        boolean bulk = player.isShiftKeyDown();
        // A non-sneaking right-click on the coloured square on the front counter opens the owner configuration screen.
        boolean configClick = !bulk && isConfigRegion(state, pos, hitResult);

        if (level.isClientSide)
            return (stack.isEmpty() && !configClick)
                ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.SUCCESS;

        if (configClick && isTrusted(player, level, pos)) {
            withBlockEntityDo(level, pos,
                    be -> Utils.openScreen((ServerPlayer) player, be, be::sendToMenu));
            return ItemInteractionResult.SUCCESS;
        }

        // Empty-handed clicks that aren't opening the config do nothing (avoids spurious "no money" messages).
        if (stack.isEmpty())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        withBlockEntityDo(level, pos, be -> be.tryTransaction(player, hand, bulk));
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        // Empty-handed owner clicking the front marker still opens the configuration screen.
        if (!player.isShiftKeyDown() && isConfigRegion(state, pos, hitResult)) {
            if (level.isClientSide)
                return InteractionResult.SUCCESS;
            if (isTrusted(player, level, pos)) {
                withBlockEntityDo(level, pos,
                        be -> Utils.openScreen((ServerPlayer) player, be, be::sendToMenu));
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    /**
     * @return true if the click landed on the coloured marker square at the lower centre of the counter's
     * front face (green on the creative vendor, pink on the normal vendor), which opens the owner
     * configuration screen. The face along the facing axis is accepted on both sides so the marker works
     * regardless of how the model happens to be rotated; only a trusted player ever triggers it.
     */
    private static boolean isConfigRegion(BlockState state, BlockPos pos, BlockHitResult hitResult) {
        Direction front = state.getValue(HORIZONTAL_FACING);
        Direction face = hitResult.getDirection();
        if (face.getAxis().isVertical())
            return false;
        if (face.getAxis() != front.getAxis())
            return false; // only the front/back faces (the marker is drawn on the front)

        net.minecraft.world.phys.Vec3 rel = hitResult.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        double y = rel.y;
        double along = face.getAxis() == Direction.Axis.X ? rel.z : rel.x;
        // the marker sits on the lower counter (y 0..0.5), centred horizontally
        return y >= 0.06 && y <= 0.48 && along >= 0.28 && along <= 0.72;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType pathComputationType) {
        return false;
    }

    @Override
    public float getDestroyProgress(@NotNull BlockState state, @NotNull Player player, @NotNull BlockGetter level, @NotNull BlockPos pos) {
        if (!isTrusted(player, level, pos)) {
            return 0.0f;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return voxelShape;
    }
}