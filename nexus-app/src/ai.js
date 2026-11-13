// NEXUS privacy-first fail-closed AI boundary.
// No prompt, file content, API key, or chat history is sent to a remote service.
export function getConfig() {
  return { provider: "on-device", key: "", model: "not-installed" };
}
export function saveConfig() {
  // Remote provider credentials are intentionally unsupported in private mode.
}
export async function askAI() {
  throw new Error("Private mode is active. On-device AI runtime abhi install nahi hua; is liye message kisi cloud provider ko nahi bheja gaya.");
}
export async function generateImage() {
  throw new Error("Cloud image generation is disabled in private mode. Local image model is not installed.");
}
export const providerList = [];
