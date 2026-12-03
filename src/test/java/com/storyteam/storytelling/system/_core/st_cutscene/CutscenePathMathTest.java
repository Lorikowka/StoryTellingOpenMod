package com.storyteam.storytelling.system._core.st_cutscene;

public final class CutscenePathMathTest {
   public static void main(String[] args) {
      // This part of the shared calculation must work before loading any renderer.
      check(-10, 350);
      check(370, 10);
      check(-370, 350);
      check(720, 0);
      check(22.5f, 22.5f);
      System.out.println("Cutscene trajectory: yaw normalized without loading a client renderer");
   }

   private static void check(float yaw, float expected) {
      float actual = CutscenePathMath.transformYaw(yaw);
      if (actual != expected) throw new AssertionError(yaw + ": expected " + expected + ", got " + actual);
   }
}
