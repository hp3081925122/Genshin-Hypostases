package org.hp.genshinhypostases.curio;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import org.hp.genshinhypostases.ModRegistry;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;

// 无相饰品佩戴状态查询工具：统一封装 Curios 栏位检测与同款饰品去重判定。
public final class HypostasisCurioHelper {

    public static boolean isWearing(@Nullable LivingEntity entity, Item item) {
        if (entity == null) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> handler.findFirstCurio(item).isPresent())
                .orElse(false);
    }

    // 检测除目标槽位本身外，实体是否已在其他饰品格佩戴了同款饰品（防止重复叠加）
    public static boolean isWearingInOtherSlot(@Nullable LivingEntity entity, Item item, SlotContext targetSlot) {
        if (entity == null) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> {
                    List<SlotResult> found = handler.findCurios(item);
                    for (SlotResult result : found) {
                        SlotContext ctx = result.slotContext();
                        if (!ctx.identifier().equals(targetSlot.identifier()) || ctx.index() != targetSlot.index()) {
                            return true;
                        }
                    }
                    return false;
                })
                .orElse(false);
    }

    public static boolean hasLightningPrism(@Nullable LivingEntity entity) {
        return isWearing(entity, ModRegistry.LIGHTNING_PRISM.get());
    }

    public static boolean hasHurricaneSeed(@Nullable LivingEntity entity) {
        return isWearing(entity, ModRegistry.HURRICANE_SEED.get());
    }

    public static boolean hasCrystallineBloom(@Nullable LivingEntity entity) {
        return isWearing(entity, ModRegistry.CRYSTALLINE_BLOOM.get());
    }

    public static boolean hasQuelledCreeper(@Nullable LivingEntity entity) {
        return isWearing(entity, ModRegistry.QUELLED_CREEPER.get());
    }

    private HypostasisCurioHelper() {
    }
}
