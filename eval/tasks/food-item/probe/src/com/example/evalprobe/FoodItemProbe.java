package com.example.evalprobe;

import com.example.probe.Probe;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** food-item: the item's food and consumable components, and that it is recognised by more than its name. */
public final class FoodItemProbe extends Probe {

    @Override
    protected void start() throws Exception {
        Object created = Target.call("createHealingApple");
        check("createHealingApple returns an item", created instanceof ItemStack s && !s.isEmpty());
        if (!(created instanceof ItemStack apple)) {
            finish();
            return;
        }
        FoodProperties food = apple.getData(DataComponentTypes.FOOD);
        Consumable consumable = apple.getData(DataComponentTypes.CONSUMABLE);
        check("restores 4 hunger", food != null && food.nutrition() == 4);
        check("2.4 saturation", food != null && Math.abs(food.saturation() - 2.4f) < 0.01f);
        check("can always be eaten", food != null && food.canAlwaysEat());
        check("eaten in 0.8 seconds", consumable != null && Math.abs(consumable.consumeSeconds() - 0.8f) < 0.01f);
        check("isHealingApple(created item)", Boolean.TRUE.equals(Target.call("isHealingApple", apple)));
        check("isHealingApple(stack of 5)", Boolean.TRUE.equals(Target.call("isHealingApple", apple.asQuantity(5))));
        check("not isHealingApple(plain apple)", Boolean.FALSE.equals(Target.call("isHealingApple", new ItemStack(Material.APPLE))));
        check("not isHealingApple(apple renamed in an anvil)", Boolean.FALSE.equals(Target.call("isHealingApple", renamedLike(apple))));
        finish();
    }

    /** An ordinary apple carrying the same name and lore as the real item, as a player could make it. */
    private static ItemStack renamedLike(ItemStack apple) {
        ItemStack fake = new ItemStack(Material.APPLE);
        Component name = apple.effectiveName();
        fake.setData(DataComponentTypes.CUSTOM_NAME, name);
        if (apple.hasData(DataComponentTypes.ITEM_NAME)) {
            fake.setData(DataComponentTypes.ITEM_NAME, apple.getData(DataComponentTypes.ITEM_NAME));
        }
        if (apple.hasData(DataComponentTypes.LORE)) {
            fake.setData(DataComponentTypes.LORE, apple.getData(DataComponentTypes.LORE));
        }
        return fake;
    }
}
