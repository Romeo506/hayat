const PROVIDERS = {
  groq: { label: "Groq", endpoint: "https://api.groq.com/openai/v1/chat/completions", model: "llama-3.3-70b-versatile" },
  openai: { label: "OpenAI", endpoint: "https://api.openai.com/v1/chat/completions", model: "gpt-4o-mini" },
  openrouter: { label: "OpenRouter", endpoint: "https://openrouter.ai/api/v1/chat/completions", model: "meta-llama/llama-3.3-70b-instruct:free" }
};

export function getConfig() {
  return { provider: localStorage.getItem("nexus_provider") || "groq", key: localStorage.getItem("nexus_key") || "", model: localStorage.getItem("nexus_model") || "" };
}
export function saveConfig({provider,key,model}) {
  localStorage.setItem("nexus_provider", provider);
  localStorage.setItem("nexus_key", key.trim());
  localStorage.setItem("nexus_model", model.trim());
}
export async function askAI(messages, options={}) {
  const cfg=getConfig();
  if (!cfg.key) throw new Error("Settings mein pehle AI provider ki API key add karo.");
  if (cfg.provider === "gemini") {
    const model=cfg.model || "gemini-2.0-flash";
    const contents=messages.filter(m=>m.role!=="system").map(m=>({role:m.role==="assistant"?"model":"user",parts:[{text:m.content}]}));
    const system=messages.find(m=>m.role==="system")?.content;
    const response=await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${encodeURIComponent(cfg.key)}`,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({contents, ...(system?{systemInstruction:{parts:[{text:system}]}}:{}),generationConfig:{temperature:0.7,maxOutputTokens:4096}})});
    const data=await response.json();
    if(!response.ok) throw new Error(data.error?.message || "Gemini request failed");
    return data.candidates?.[0]?.content?.parts?.map(p=>p.text||"").join("") || "AI ne empty response diya.";
  }
  const p=PROVIDERS[cfg.provider] || PROVIDERS.groq;
  const response=await fetch(p.endpoint,{method:"POST",headers:{"Content-Type":"application/json",Authorization:`Bearer ${cfg.key}`},body:JSON.stringify({model:cfg.model||p.model,messages,temperature:0.7,max_tokens:4096})});
  const data=await response.json();
  if(!response.ok) throw new Error(data.error?.message || `AI request failed (${response.status})`);
  return data.choices?.[0]?.message?.content || "AI ne empty response diya.";
}
export async function generateImage(prompt) {
  const cfg=getConfig();
  if(!cfg.key) throw new Error("Settings mein API key add karo.");
  if(cfg.provider!=="openai") throw new Error("Image generation ke liye OpenAI provider select karo. Is API par charges ho sakte hain.");
  const response=await fetch("https://api.openai.com/v1/images/generations",{method:"POST",headers:{"Content-Type":"application/json",Authorization:`Bearer ${cfg.key}`},body:JSON.stringify({model:"gpt-image-1",prompt,size:"1024x1024",n:1})});
  const data=await response.json();
  if(!response.ok) throw new Error(data.error?.message || "Image generation failed");
  return data.data?.[0]?.b64_json ? `data:image/png;base64,${data.data[0].b64_json}` : data.data?.[0]?.url;
}
export const providerList = [
  {id:"groq",name:"Groq (fast/free tier)",model:"llama-3.3-70b-versatile"},
  {id:"gemini",name:"Google Gemini",model:"gemini-2.0-flash"},
  {id:"openai",name:"OpenAI",model:"gpt-4o-mini"},
  {id:"openrouter",name:"OpenRouter",model:"meta-llama/llama-3.3-70b-instruct:free"}
];
