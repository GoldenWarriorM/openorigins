package com.openorigins.client.mixin;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the chat input box so tab-completion can inspect the typed word. */
@Mixin(ChatScreen.class)
public interface ChatScreenAccessor {
  @Accessor("input")
  EditBox openorigins$input();
}
