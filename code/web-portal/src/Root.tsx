import { Suspense, lazy } from 'react'
import App from './App.tsx'

// Tải lười để code của /panel không nằm trong bundle của điện thoại nhân viên.
const Panel = lazy(() => import('./panel/Panel.tsx'))

// /panel: bảng điều khiển cho người thuyết trình (laptop). Mọi đường dẫn khác là app nhân viên.
export default function Root() {
  const isPanel = window.location.pathname.replace(/\/+$/, '') === '/panel'
  return isPanel ? (
    <Suspense fallback={null}>
      <Panel />
    </Suspense>
  ) : (
    <App />
  )
}
