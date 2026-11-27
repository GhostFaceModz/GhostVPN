import { contextBridge, ipcRenderer } from "electron";
import type { AppState, ImportResult } from "../shared/types";

const api = {
  getState: (): Promise<AppState> => ipcRenderer.invoke("state:get"),
  connect: (): Promise<AppState> => ipcRenderer.invoke("tunnel:connect"),
  disconnect: (): Promise<AppState> => ipcRenderer.invoke("tunnel:disconnect"),
  importText: (text: string): Promise<ImportResult> => ipcRenderer.invoke("profile:import", text),
  setKillSwitch: (enabled: boolean): Promise<AppState> => ipcRenderer.invoke("pref:kill", enabled),
  setStartOnBoot: (enabled: boolean): Promise<AppState> => ipcRenderer.invoke("pref:boot", enabled),
  openWireGuardDownload: (): Promise<void> => ipcRenderer.invoke("app:download-wireguard"),
  command: (name: string, payload?: Record<string, unknown>): Promise<unknown> => ipcRenderer.invoke("cmd", name, payload),
  onState: (callback: (state: AppState) => void): (() => void) => {
    const listener = (_event: unknown, state: AppState): void => callback(state);
    ipcRenderer.on("state", listener);
    return () => ipcRenderer.removeListener("state", listener);
  },
  onInvite: (callback: (text: string) => void): (() => void) => {
    const listener = (_event: unknown, text: string): void => callback(text);
    ipcRenderer.on("invite", listener);
    return () => ipcRenderer.removeListener("invite", listener);
  },
};

contextBridge.exposeInMainWorld("ghost", api);

export type GhostApi = typeof api;
