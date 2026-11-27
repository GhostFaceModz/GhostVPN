/// <reference types="vite/client" />

declare module "*.svg" {
  const src: string;
  export default src;
}

import type { AppState, ImportResult } from "../shared/types";

export interface GhostApi {
  getState: () => Promise<AppState>;
  connect: () => Promise<AppState>;
  disconnect: () => Promise<AppState>;
  importText: (text: string) => Promise<ImportResult>;
  setKillSwitch: (enabled: boolean) => Promise<AppState>;
  setStartOnBoot: (enabled: boolean) => Promise<AppState>;
  openWireGuardDownload: () => Promise<void>;
  command: (name: string, payload?: Record<string, unknown>) => Promise<unknown>;
  onState: (callback: (state: AppState) => void) => () => void;
  onInvite: (callback: (text: string) => void) => () => void;
}

declare global {
  interface Window {
    ghost: GhostApi;
  }
}

export {};
