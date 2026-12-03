package com.storyteam.storytelling.system._core.st_cutscene;

import com.storyteam.storytelling.util.MathUtils;
import com.storyteam.storytelling.util.interpolation.Interpolation;
import com.storyteam.storytelling.util.splines.Spline;
import com.storyteam.storytelling.util.world.Location;
import net.minecraft.util.Mth;

/** Camera interpolation shared by client and dedicated server without loading the renderer. */
final class CutscenePathMath {
   private CutscenePathMath() {}

   static Location getCurrentCameraLocation(
      Location fallbackStartPos, Spline spline, Interpolation timeInterpolation, Interpolation lookInterpolation, int time, int maxTime, float pticks
   ) {
      if (spline != null) {
         float percent = Mth.clamp(timeInterpolation.interpolate(((float)time + pticks) / (float)maxTime), 0.0F, 1.0F);
         int pointCount = spline.points.length - 1;
         float globalPercent = percent * (float)pointCount;
         int id = (int)globalPercent;
         float localPercent = globalPercent - (float)id;
         Location splinePoint = spline.getLocalPoint(id, localPercent);
         float yaw;
         float pitch;
         if (id + 1 < spline.points.length) {
            Location currentPoint = spline.points[id];
            Location nextPoint = spline.points[id + 1];
            float cyaw = currentPoint.getYaw();
            float nyaw = nextPoint.getYaw();
            float cpitch = currentPoint.getPitch();
            float npitch = nextPoint.getPitch();
            float l = lookInterpolation.interpolate(localPercent);
            if (Math.abs(nyaw - cyaw) > 180.0F) {
               if (cyaw > nyaw) {
                  yaw = MathUtils.lerpThroughBoundaries(nyaw, cyaw, 1.0F - l, 0.0F, 360.0F);
               } else {
                  yaw = MathUtils.lerpThroughBoundaries(cyaw, nyaw, l, 0.0F, 360.0F);
               }
            } else {
               yaw = Mth.lerp(l, cyaw, nyaw);
            }

            pitch = Mth.lerp(l, cpitch, npitch);
         } else {
            Location finalPoint = spline.points[spline.points.length - 1];
            yaw = finalPoint.getYaw();
            pitch = finalPoint.getPitch();
         }

         return new Location(fallbackStartPos.getDimension(), splinePoint.x, splinePoint.y, splinePoint.z, yaw, pitch);
      } else {
         return fallbackStartPos;
      }
   }

   static float transformYaw(float yaw) {
      if (yaw >= 0.0F) {
         yaw %= 360.0F;
      } else {
         yaw = yaw % 360.0F + 360.0F;
      }

      return yaw;
   }
}
