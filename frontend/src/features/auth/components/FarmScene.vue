<script setup lang="ts">
defineProps<{ paused: boolean }>()
</script>

<template>
  <div class="pasture" :class="{ paused }" aria-hidden="true">
    <div class="panorama">
      <div class="flight">
        <img src="/brand/login/butterfly.webp" width="144" height="144" alt="" />
      </div>
    </div>
    <img class="cloud" src="/brand/login/cloud.webp" width="720" height="240" alt="" />
    <img class="balloon" src="/brand/login/balloon.webp" width="336" height="466" alt="" />
  </div>
</template>

<style scoped>
.pasture {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  z-index: -1;
  container-type: size;
}
/* The butterfly follows the piglet through crops. Sky elements stay in the visible sky. */
.panorama {
  position: absolute;
  width: max(100%, 100cqh * 1672 / 941);
  aspect-ratio: 1672 / 941;
  left: 22%;
  top: 50%;
  transform: translate(-22%, -50%);
  background: var(--scene-image) center / cover;
}
.cloud,
.balloon,
.flight {
  position: absolute;
  height: auto;
}
.cloud {
  width: min(16%, 28cqh);
  left: 29%;
  top: 2.5%;
  opacity: var(--cloud-opacity, .77);
}
.balloon {
  width: min(6.4%, 11cqh);
  left: 45%;
  top: 15%;
  transform-origin: 50% 34%;
  filter: var(--balloon-light, none);
}
.flight {
  width: 2.5%;
  left: 25.5%;
  top: 53%;
}
.flight img { transform-origin: 30% 64%; }

@media (prefers-reduced-motion: no-preference) and (forced-colors: none) {
  .cloud { animation: drift 24s ease-in-out infinite; }
  .balloon { animation: float 24s ease-in-out infinite; }
  .flight { animation: approach 12s ease-in-out infinite; }
  .flight img { animation: flutter .4s ease-in-out infinite; }
  .pasture.paused *,
  :root[data-mz-keyboard] .entry:focus-within + .pasture * {
    animation-play-state: paused;
  }
}
@keyframes drift {
  50% { transform: translateX(65%); }
}
@keyframes float {
  25% { transform: translate(48%, -27%) rotate(3deg); }
  50% { transform: translate(86%, -5%); }
  75% { transform: translate(40%, 20%) rotate(-4deg); }
}
/* The butterfly lands on the raised snout, rests, then arcs back to the clover. */
@keyframes approach {
  0%, 100% { transform: translate(0, 0) rotate(-12deg); }
  10% { transform: translate(70%, -45%) rotate(8deg); }
  21% { transform: translate(15%, 20%) rotate(-18deg); }
  30%, 40% { transform: translate(-58%, 50%) rotate(-7deg); }
  49% { transform: translate(42%, -51%) rotate(9deg); }
  62% { transform: translate(210%, -8%) rotate(18deg); }
  74% { transform: translate(295%, 110%) rotate(-2deg); }
  85% { transform: translate(130%, 155%) rotate(-14deg); }
}
@keyframes flutter {
  50% { transform: perspective(100px) rotateY(58deg) rotate(-8deg); }
}
@media (max-width: 1199px) {
  .balloon { left: 41%; width: 4.8%; }
}
@media (max-width: 680px), (max-aspect-ratio: 6/5) {
  .pasture {
    position: relative;
    grid-row: 1;
    margin-bottom: -24px;
  }
  .panorama { left: 13%; transform: translate(-13%, -50%); }
  .balloon { left: 69%; top: max(74px, 19%); width: min(11%, 10cqh); }
  .cloud { left: 39%; top: 5%; width: 28%; }
}
@media (forced-colors: active) {
  .pasture { visibility: hidden; }
}
</style>
