package com.storyteam.storytelling.system.lockpicking.data;

import lombok.Generated;

public enum LockComplexity {
   BRONZE("Новичок", 9334346),
   SILVER("Бывалый", 10860727),
   GOLD("Мастер", 16242770),
   DIAMOND("Эксперт", 4776415),
   IMPOSSIBLE("Невозможно", 16737860);

   public final String title;
   public final int color;

   @Generated
   private LockComplexity(String title, int color) {
      this.title = title;
      this.color = color;
   }
}
