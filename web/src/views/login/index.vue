<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useAuthStore } from '@/store/modules/auth';
import { $jpm } from '@/components/jpmUi';
import campusBg from '@/assets/imgs/wenhua-campus-bg.jpg';
import wenhuaLogo from '@/assets/imgs/wenhua-logo.png';

defineOptions({ name: 'LoginPage' });

const authStore = useAuthStore();

const form = reactive({
  account: '',
  password: '',
  captcha: ''
});

const captchaCanvas = ref<HTMLCanvasElement | null>(null);
const captchaCode = ref('');

const CAPTCHA_CHARS = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';

function randomInt(min: number, max: number) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

function drawCaptcha() {
  const canvas = captchaCanvas.value;
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const width = canvas.width;
  const height = canvas.height;

  ctx.clearRect(0, 0, width, height);
  ctx.fillStyle = '#f8f9fc';
  ctx.fillRect(0, 0, width, height);

  for (let i = 0; i < 30; i += 1) {
    ctx.fillStyle = `rgba(${randomInt(90, 180)}, ${randomInt(90, 180)}, ${randomInt(90, 180)}, 0.42)`;
    ctx.beginPath();
    ctx.arc(randomInt(2, width - 2), randomInt(2, height - 2), randomInt(1, 1.8), 0, Math.PI * 2);
    ctx.fill();
  }

  let code = '';
  const palette = ['#1d4ed8', '#15803d', '#6d28d9', '#b91c1c', '#0f766e', '#1e293b'];
  for (let i = 0; i < 4; i += 1) {
    const ch = CAPTCHA_CHARS[randomInt(0, CAPTCHA_CHARS.length - 1)];
    code += ch;

    const x = 14 + i * 22 + randomInt(-2, 2);
    const y = height / 2 + randomInt(6, 9);
    const angle = (randomInt(-16, 16) * Math.PI) / 180;

    ctx.save();
    ctx.translate(x, y);
    ctx.rotate(angle);
    ctx.font = `700 ${randomInt(21, 23)}px "Segoe UI", Arial, sans-serif`;
    ctx.fillStyle = palette[randomInt(0, palette.length - 1)];
    ctx.fillText(ch, -5, 0);
    ctx.restore();
  }
  captchaCode.value = code;

  for (let i = 0; i < 3; i += 1) {
    ctx.strokeStyle = `rgba(${randomInt(60, 160)}, ${randomInt(60, 160)}, ${randomInt(60, 160)}, 0.5)`;
    ctx.lineWidth = 1.1;
    ctx.beginPath();
    ctx.moveTo(randomInt(0, 14), randomInt(4, height - 4));
    ctx.bezierCurveTo(
      randomInt(22, 46),
      randomInt(2, height - 2),
      randomInt(56, 84),
      randomInt(2, height - 2),
      randomInt(width - 12, width),
      randomInt(4, height - 4)
    );
    ctx.stroke();
  }
}

async function handleSubmit() {
  const account = form.account.trim();
  if (!account) {
    $jpm.$message.warning('请输入用户名');
    return;
  }
  if (!form.password) {
    $jpm.$message.warning('请输入密码');
    return;
  }
  const inputCaptcha = form.captcha.trim();
  if (!inputCaptcha) {
    $jpm.$message.warning('请输入验证码');
    return;
  }
  if (inputCaptcha.toLowerCase() !== captchaCode.value.toLowerCase()) {
    $jpm.$message.error('验证码错误，请重新输入');
    form.captcha = '';
    drawCaptcha();
    return;
  }

  try {
    await authStore.login(account, form.password);
  } catch (err: any) {
    $jpm.$message.error(err?.message || '登录失败，请稍后重试');
    form.captcha = '';
    drawCaptcha();
  }
}

onMounted(() => {
  drawCaptcha();
});
</script>

<template>
  <div class="wh-login-page" :style="{ backgroundImage: `url(${campusBg})` }">
    <div class="wh-login-card">
      <!-- 左侧品牌展示区 -->
      <div class="wh-login-left">
        <div class="wh-brand-wrap">
          <img :src="wenhuaLogo" alt="文华学院" class="wh-logo-img" />
          <h1 class="wh-system-title">设施升级管理系统</h1>
        </div>
      </div>

      <!-- 右侧登录表单区 -->
      <div class="wh-login-right">
        <div class="wh-form-wrap">
          <h2 class="wh-form-heading">登录 / 注册</h2>
          <div class="wh-form-sub">密码登录</div>

          <div class="wh-field-list">
            <NInput
              v-model:value="form.account"
              class="wh-input"
              placeholder="请输入用户名"
              :input-props="{ autocomplete: 'username' }"
              @keyup.enter="handleSubmit"
            />

            <NInput
              v-model:value="form.password"
              class="wh-input"
              type="password"
              show-password-on="click"
              placeholder="请输入密码"
              :input-props="{ autocomplete: 'current-password' }"
              @keyup.enter="handleSubmit"
            />

            <div class="wh-captcha-row">
              <NInput
                v-model:value="form.captcha"
                class="wh-input wh-captcha-input"
                placeholder="请输入验证码"
                :maxlength="4"
                @keyup.enter="handleSubmit"
              />
              <canvas
                ref="captchaCanvas"
                class="wh-captcha-box"
                width="102"
                height="38"
                title="点击刷新验证码"
                @click="drawCaptcha"
              />
            </div>
          </div>

          <NButton
            class="wh-submit-btn"
            type="primary"
            block
            round
            :loading="authStore.loginLoading"
            @click="handleSubmit"
          >
            登录
          </NButton>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.wh-login-page {
  position: relative;
  width: 100%;
  height: 100%;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background-size: cover;
  background-position: center;
  background-repeat: no-repeat;
  overflow: hidden;
}

.wh-login-card {
  width: min(740px, 100%);
  min-height: 396px;
  display: flex;
  border-radius: 18px;
  overflow: hidden;
  box-shadow: 0 18px 44px rgba(15, 23, 42, 0.22);
  border: 1px solid rgba(255, 255, 255, 0.48);
}

.wh-login-left {
  flex: 0 0 44%;
  background: rgba(250, 251, 254, 0.88);
  backdrop-filter: blur(14px);
  -webkit-backdrop-filter: blur(14px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 36px 28px;
}

.wh-brand-wrap {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.wh-logo-img {
  width: min(232px, 90%);
  height: auto;
  display: block;
  object-fit: contain;
  user-select: none;
}

.wh-system-title {
  margin-top: 44px;
  font-size: 21px;
  font-weight: 700;
  color: #3a3f47;
  letter-spacing: 0.06em;
  line-height: 1.4;
}

.wh-login-right {
  flex: 1;
  background: rgba(244, 246, 251, 0.7);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 36px 40px;
}

.wh-form-wrap {
  width: 100%;
  max-width: 330px;
}

.wh-form-heading {
  font-size: 20px;
  font-weight: 700;
  color: #1f2329;
  letter-spacing: 0.02em;
  margin-bottom: 20px;
}

.wh-form-sub {
  font-size: 13.5px;
  font-weight: 500;
  color: #374151;
  margin-bottom: 14px;
}

.wh-field-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.wh-input {
  --n-height: 38px !important;
  --n-border-radius: 6px !important;
  --n-color: #ffffff !important;
  --n-color-focus: #ffffff !important;
  --n-border: 1px solid rgba(255, 255, 255, 0.92) !important;
  --n-border-hover: 1px solid rgba(99, 115, 245, 0.55) !important;
  --n-border-focus: 1px solid #6373f5 !important;
  --n-box-shadow-focus: 0 0 0 2px rgba(99, 115, 245, 0.16) !important;
  --n-placeholder-color: #a8aeb8 !important;
  --n-font-size: 13.5px !important;
}

.wh-captcha-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.wh-captcha-input {
  flex: 1;
}

.wh-captcha-box {
  flex: 0 0 102px;
  width: 102px;
  height: 38px;
  border-radius: 6px;
  background: #f8f9fc;
  cursor: pointer;
  display: block;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
  transition: opacity 0.15s ease;
}

.wh-captcha-box:hover {
  opacity: 0.9;
}

.wh-submit-btn {
  margin-top: 24px;
  height: 40px !important;
  font-size: 14px !important;
  font-weight: 500;
  letter-spacing: 0.12em;
  --n-color: #6373f5 !important;
  --n-color-hover: #5364eb !important;
  --n-color-pressed: #4556dc !important;
  --n-color-focus: #5364eb !important;
  --n-border: 1px solid #6373f5 !important;
  --n-border-hover: 1px solid #5364eb !important;
  --n-border-pressed: 1px solid #4556dc !important;
  --n-border-focus: 1px solid #5364eb !important;
}

@media (max-width: 720px) {
  .wh-login-card {
    flex-direction: column;
    min-height: auto;
  }

  .wh-login-left {
    flex: none;
    padding: 28px 20px 22px;
  }

  .wh-system-title {
    margin-top: 22px;
    font-size: 19px;
  }

  .wh-login-right {
    padding: 26px 24px 30px;
  }
}
</style>
