<script lang="ts">
export default {}
</script>

<style>
page {
  background: #f5f9f7;
  color: #163d34;
}

page {
  font-size: 30rpx;
  line-height: 1.55;
}
.screen {
  padding: 30rpx 30rpx calc(180rpx + env(safe-area-inset-bottom));
}
.line {
  display: flex;
  align-items: center;
  gap: 18rpx;
}
.grow {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
.logo {
  height: 88rpx;
  width: 88rpx;
  border-radius: 28rpx;
}
.hero {
  width: 100%;
  height: 260rpx;
  border-radius: 28rpx;
  margin: 24rpx 0;
}
.heading {
  font-size: 36rpx;
  font-weight: 650;
}
.muted {
  font-size: 26rpx;
  color: #516d66;
}
.card,
.warning {
  margin: 24rpx 0;
  padding: 26rpx;
  background: #fff;
  border-radius: 26rpx;
  overflow-wrap: anywhere;
}
.warning {
  background: #ffefe4;
  color: #923910;
}
button,
input,
textarea,
picker {
  font-size: 30rpx;
  margin: 18rpx 0;
}
input,
textarea,
picker {
  padding: 22rpx;
  background: #f3f7f6;
  border-radius: 16rpx;
  width: auto;
}
button {
  border-radius: 20rpx;
  color: #145643;
  background: #e8f5ef;
}
button::after {
  border: none;
}
button[type='primary'] {
  background: #007c60;
}
.dock {
  position: fixed;
  background: white;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom));
  text-align: center;
  font-size: 24rpx;
  color: #526b66;
  border-top: 1px solid #d9e9e4;
}
.icon {
  display: block;
  margin: auto;
  height: 56rpx;
  width: 56rpx;
}
.selected {
  color: #007c60;
  font-weight: 700;
}
</style>
