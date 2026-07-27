import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { ShellFrame } from './shell/ShellFrame';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ShellFrame />
  </StrictMode>,
);
