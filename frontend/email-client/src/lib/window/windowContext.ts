import { setContext, getContext } from "svelte";
import { createWindowManager, type WindowRegistry, type WindowManagerConfig } from "./windowStore";

const WINDOW_CONTEXT_KEY = Symbol("window-context");

/** Creates a manager (if needed) and registers it in Svelte context. */
export function initWindowContext(config?: WindowManagerConfig) {
  const manager = createWindowManager(config);
  setContext(WINDOW_CONTEXT_KEY, manager);
  return manager;
}

/** Registers an existing window manager in Svelte context. */
export function provideWindowContext(manager: WindowRegistry) {
  if (!manager) throw new Error("Window manager required for context");
  setContext(WINDOW_CONTEXT_KEY, manager);
}

export function useWindowContext() {
  const ctx = getContext<WindowRegistry | undefined>(WINDOW_CONTEXT_KEY);
  if (!ctx) {
    throw new Error("Window context not found. Ensure WindowProvider wraps this component.");
  }
  return ctx;
}
