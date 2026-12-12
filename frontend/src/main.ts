import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from './App.vue'
import { installSessionInterceptors } from './api/http'
import { createAppRouter } from './router'
import { useAuthStore } from './stores/auth'

const pinia = createPinia()
const router = createAppRouter(pinia)
const auth = useAuthStore(pinia)

installSessionInterceptors({
    token: () => auth.accessToken,
    revision: () => auth.sessionRevision,
    expire: auth.expire,
    unauthorized: (passwordRequest) => {
        ElMessage.warning(
            passwordRequest
                ? '当前密码错误或会话已失效，请重新登录。'
                : '登录已失效，请重新登录。',
        )
        void router.replace({ name: 'login' })
    },
    forbidden: () => ElMessage.warning('当前账号没有执行此操作的权限。'),
})

createApp(App).use(pinia).use(router).mount('#app')
