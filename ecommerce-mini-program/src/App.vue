<script>
export default {}
</script>
<style>
page {
  background: #f5f6f1;
  color: #193832;
  font: 29rpx/1.65 sans-serif;
}
.page {
  padding: 28rpx 28rpx 70rpx;
}
.card,
.hero {
  padding: 30rpx;
  border-radius: 30rpx;
  background: white;
  margin-bottom: 22rpx;
  overflow-wrap: anywhere;
}
.hero {
  background: linear-gradient(125deg, #104237, #24745d);
  color: white;
}
.title {
  font-size: 38rpx;
  font-weight: bold;
  margin: 10rpx 0;
}
.hero .title {
  font-size: 48rpx;
}
.muted {
  color: #68756f;
  font-size: 26rpx;
  margin: 10rpx 0;
}
.price {
  color: #af461d;
  font-size: 34rpx;
  font-weight: bold;
}
.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 14rpx;
  flex-wrap: wrap;
  margin: 16rpx 0;
}
.row input {
  flex: 1;
  min-width: 0;
  margin: 0;
}
input,
.pill {
  padding: 20rpx 24rpx;
  background: #e9efea;
  border-radius: 18rpx;
  margin: 16rpx 0;
}
button,
.pill {
  box-sizing: border-box;
  min-width: 44px;
  min-height: 44px;
  font-size: 28rpx;
  line-height: 1.6;
  padding: 16rpx 24rpx;
  background: #e1efe8;
  color: #12523e;
  border-radius: 18rpx;
  margin: 0;
}
button:after {
  border: none;
}
.main {
  background: #10634e;
  color: white;
}
.hero button {
  background: #d4f5a9;
}
.warn {
  box-sizing: border-box;
  min-height: 44px;
  color: #a43416;
  background: #fff0e5;
  padding: 16rpx;
  border-radius: 16rpx;
  margin: 12rpx 0;
}
.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20rpx;
}
.grid .card {
  padding: 18rpx;
  margin: 0;
}
.art,
image {
  height: 260rpx;
  width: 100%;
  background: #f3ebd9;
  color: #865635;
  border-radius: 22rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 70rpx;
}
.grid .card:nth-child(3n) .art {
  background: #dceae0;
  color: #285e4b;
}
.strip {
  white-space: nowrap;
  width: 100%;
  margin-bottom: 20rpx;
}
.strip text {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-right: 12rpx;
}
.dock-page {
  padding-bottom: 112px;
  padding-bottom: calc(112px + env(safe-area-inset-bottom));
}
.dock {
  position: fixed;
  z-index: 10;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  align-items: center;
  gap: 16rpx;
  padding: 18rpx 24rpx;
  padding-bottom: calc(18rpx + env(safe-area-inset-bottom));
  background: white;
  border-top: 1px solid #e1ebe5;
  box-shadow: 0 -8rpx 32rpx rgba(16, 66, 55, .06);
}
.dock button { flex: none; white-space: nowrap; font-weight: 600; }
.dock .main { padding: 20rpx 32rpx; }
.dock .amount {
  flex: 1;
  min-width: 0;
  color: #52685f;
  font-size: 24rpx;
  text-align: right;
  line-height: 1.3;
  overflow-wrap: anywhere;
}
.buy-bar button { flex: 1; padding: 20rpx 8rpx; }
.stepper {
  display: inline-flex;
  align-items: center;
  border-radius: 18rpx;
  background: #f5f6f1;
}
.stepper button {
  width: 88rpx;
  height: 88rpx;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 36rpx;
}
.stepper text { min-width: 84rpx; text-align: center; font-weight: 600; }
</style>
