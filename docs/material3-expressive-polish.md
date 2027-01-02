# Materialless expressive component contract

This polish is opt-in to the existing Materialless surfaces. Keep original Telegram and iOS recorder styles separate, preserve existing user options, and do not replace a working media player merely for visual uniformity.

## Shared visual behavior

- Use a connected control group when actions belong together: larger outer corners, smaller inside corners, a consistent gap, a clear main action. Respect the user's existing themes, radius and icon pack. Keep the actual hit targets and popup anchors stable while the visible segment reacts to pressure.
- Use the existing surface and on-surface roles for cards and secondary actions, an accent for the main action, and a distinct error/danger role for destructive actions. Keep text readable on theme and avatar-derived colors.
- `MaterialSpring` wraps the already shipped AndroidX spring animation with normalized fraction, retargeting from live velocity, fast/default/slow spatial and non-overshooting effects. Use `force()` only when a custom existing spring needs matching tokens. Respect the existing Materialless motion preset, Android animator settings, reduced motion and power saving. An interrupted or detached press must not leave a stale active target. Flat and existing independent player/recorder animations retain their contract.
- Settings retain choice state, search and order; use larger primary destinations and compact subordinate cards. Preserve accessibility at large font scales and RTL; visible size need not equal the touch target.
- Confirmations retain their existing callbacks and disabled/confirmation requirements; visual hierarchy is not consent. The forward preview and its controls scroll independently.
- Avoid overlapping independently drawn backgrounds and controls. Keep the real native playback or recorder action bound to the displayed item.

## Official references

- [Motion physics and schemes](https://m3.material.io/styles/motion/overview/how-it-works)
- [AndroidX expressive motion tokens](https://android.googlesource.com/platform/frameworks/support/+/HEAD/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExpressiveMotionTokens.kt)
- [Connected and standard button groups](https://m3.material.io/components/button-groups/specs)
- [Shape guidance](https://m3.material.io/styles/shape/overview-principles)
- [Color roles](https://m3.material.io/styles/color/the-color-system)
- [Expressive lists](https://m3.material.io/components/lists/specs)
- [Android accessibility and touch targets](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility)
