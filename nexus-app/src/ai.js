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

// Honest no-key/offline mode: this is a small rule-based helper, not a generative LLM.
function offlineReply(messages) {
  const last = [...messages].reverse().find(m => m.role === "user")?.content?.trim() || "";
  const lower = last.toLowerCase();
  const roman = /[a-z]/i.test(last);
  let answer;
  if (/^(hi|hello|hey|salam|assalam|aoa|oye|han|hy)\b/i.test(last)) {
    answer = "Hey! 😊 Main yahan hoon. Aaj kya baat karni hai?";
  } else if (/\b(help|madad|support)\b/i.test(lower)) {
    answer = "Bilkul, main madad karne ki koshish karta hoon. Apna masla ya goal thora detail se batao.";
  } else if (/\b(sad|upset|tension|pareshan|lonely|alone|dukhi)\b/i.test(lower)) {
    answer = "Mujhe afsos hai ke tum aisa mehsoos kar rahe ho. Agar tum comfortable ho, batao kya hua—main sun raha hoon.";
  } else if (/[?؟]$/.test(last) || /\b(what|why|how|when|where|who|kaise|kyun|kya|kab|kahan)\b/i.test(lower)) {
    answer = "Main is waqt offline basic mode mein hoon, is liye is sawal ka reliable detailed jawab generate nahi kar sakta. Internet connect karke Settings mein free-tier AI provider ki API key save karo, phir main full AI response de sakta hoon.";
  } else {
    answer = "Samajh gaya. 😊 Main tumhari baat yahan locally receive kar sakta hoon, lekin bina model/API ke natural generative AI jawab nahi bana sakta. Full conversation ke liye internet aur configured AI provider chahiye.";
  }
  return "〔OFFLINE BASIC MODE — yeh scripted local fallback hai, generative AI nahi〕\n\n" + answer;
}

export async function askAI(messages, options={}) {
  const cfg=getConfig();
  if (!cfg.key) return offlineReply(messages);
  try {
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
  } catch (error) {
    if (error instanceof TypeError) return offlineReply(messages);
    throw error;
  }
}
export async function generateImage(prompt) {
  const cfg=getConfig();
  if(!cfg.key) throw new Error("Image generation ke liye API key zaroori hai.");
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
