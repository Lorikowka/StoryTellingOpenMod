package com.storyteam.storytelling;

import net.minecraft.world.item.Items;
import org.zeith.hammerlib.api.items.CreativeTab;

public interface TabsST {
   CreativeTab ITEM_GROUP = new CreativeTab(St.id("root"), b -> b.icon(Items.BOOK::getDefaultInstance));
   CreativeTab BLOCKITEMS = new CreativeTab(St.id("blockitems"), b -> b.icon(Items.BRICKS::getDefaultInstance));
   CreativeTab VANITY_TAB = new CreativeTab(St.id("clothing"), b -> b.icon(Items.LEATHER_CHESTPLATE::getDefaultInstance));
}
