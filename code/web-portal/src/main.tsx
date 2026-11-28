import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import Panel from './panel/Panel.tsx'

// /panel: bảng điều khiển cho người thuyết trình (laptop). Mọi đường dẫn khác là app nhân viên.
const isPanel = window.location.pathname.replace(/\/+$/, '') === '/panel'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {isPanel ? <Panel /> : <App />}
  </StrictMode>,
)
