import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import Components from 'unplugin-vue-components/vite'
import { defineConfig } from 'vite'

export default defineConfig({
    optimizeDeps: {
        // Resolver-generated imports must be ready before the first lazy route navigation.
        include: [
            'element-plus/es',
            ...[
                'alert',
                'base',
                'button',
                'card',
                'checkbox',
                'checkbox-group',
                'descriptions',
                'descriptions-item',
                'dialog',
                'form',
                'form-item',
                'input',
                'input-number',
                'loading',
                'message',
                'message-box',
                'option',
                'pagination',
                'popconfirm',
                'result',
                'select',
                'switch',
                'table',
                'table-column',
                'tag',
            ].map(
                (component) =>
                    `element-plus/es/components/${component}/style/css`,
            ),
        ],
    },
    server: {
        proxy: {
            '/api': 'http://127.0.0.1:8080',
        },
    },
    plugins: [
        vue(),
        AutoImport({ resolvers: [ElementPlusResolver()], dts: false }),
        Components({
            resolvers: [ElementPlusResolver()],
            dts: 'components.d.ts',
        }),
    ],
})
