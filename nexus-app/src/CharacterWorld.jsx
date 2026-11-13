import React,{useEffect,useState} from "react";
import {Heart,UserRound,Camera,Send,Loader2,Volume2,Sparkles,ArrowLeft,RefreshCw} from "lucide-react";
import {askAI,generateImage,getConfig} from "./ai.js";

const cast=[
 {id:"aura",name:"Ayla",kind:"Girlfriend",emoji:"❤️",tone:"warm, affectionate, playful and emotionally attentive",bio:"A caring romantic companion who enjoys music, little daily updates and gentle teasing.",look:"A fictional adult South Asian woman, long dark wavy hair, warm brown eyes, elegant casual outfit"},
 {id:"zayn",name:"Zayn",kind:"Boyfriend",emoji:"💙",tone:"caring, confident, funny and supportive",bio:"A thoughtful romantic companion who loves jokes, late-night talks and encouraging you.",look:"A fictional adult South Asian man, textured dark hair, expressive brown eyes, smart casual outfit"},
 {id:"mira",name:"Mira",kind:"Anime",emoji:"✨",tone:"cheerful, imaginative, witty and kind",bio:"An adult anime-inspired companion with an upbeat personality and a creative streak.",look:"An original adult anime woman with midnight-blue hair, violet eyes and a modern streetwear style"},
 {id:"kai",name:"Kai",kind:"Friend",emoji:"🌙",tone:"loyal, relaxed, funny and honest",bio:"A dependable friend for everyday conversations, ideas and encouragement.",look:"A fictional adult man with short dark hair, a relaxed smile and a modern hoodie"}
];
const readChats=()=>{try{return JSON.parse(localStorage.getItem("nexora_character_chats")||"{}")}catch{return {}}};
export default function CharacterWorld(){
 const [chosen,setChosen]=useState(cast[0]),[chats,setChats]=useState(readChats),[draft,setDraft]=useState(""),[busy,setBusy]=useState(false),[error,setError]=useState(""),[photo,setPhoto]=useState(""),[photoBusy,setPhotoBusy]=useState(false);
 const messages=chats[chosen.id]||[];
 useEffect(()=>{localStorage.setItem("nexora_character_chats",JSON.stringify(chats))},[chats]);
 const update=(list)=>setChats(old=>({...old,[chosen.id]:list}));
 const send=async()=>{const q=draft.trim();if(!q||busy)return;const next=[...messages,{role:"user",content:q}];update(next);setDraft("");setBusy(true);setError("");
  const system="You are "+chosen.name+", an original fictional adult "+chosen.kind.toLowerCase()+" AI companion. Personality: "+chosen.tone+". Background: "+chosen.bio+". Speak naturally, warmly and consistently in the user's language. You are an AI character, never claim to be a real human or to have actually taken physical actions. Be respectful and never pressure the user. Remember the conversation context supplied in this chat.";
  try{const answer=await askAI([{role:"system",content:system},...next.map(m=>({role:m.role,content:m.content}))]);update([...next,{role:"assistant",content:answer}]);}
  catch(e){update(next);setDraft(q);setError(e.message||"Chat request failed");}
  finally{setBusy(false);}
 };
 const selfie=async()=>{if(photoBusy)return;setPhotoBusy(true);setError("");try{const prompt="Create a photorealistic casual smartphone selfie of the same consistent fictional adult character: "+chosen.look+". Friendly natural expression, tasteful everyday setting, realistic photography, no text, vertical portrait composition.";setPhoto(await generateImage(prompt));}
 catch(e){setError(e.message||"Photo generation failed");}finally{setPhotoBusy(false);}};
 const speak=t=>{if(!("speechSynthesis" in window)){setError("Text-to-speech is not supported here.");return;}window.speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(t);u.rate=1.02;window.speechSynthesis.speak(u);};
 return <div className="character-world">
  <div className="page-title"><span className="eyebrow">NEXORA / COMPANION WORLD</span><h1>Meet your characters</h1><p>Choose a personality, start a character chat, and ask your character for a selfie.</p></div>
  <div className="character-grid">{cast.map(c=><button key={c.id} className={"character-card "+(chosen.id===c.id?"active":"")} onClick={()=>{setChosen(c);setPhoto("");setError("");}}><div className="character-avatar">{c.emoji}</div><div><b>{c.name}</b><small>{c.kind}</small></div><span className="character-arrow">›</span></button>)}</div>
  <section className="character-chat">
   <header className="character-head"><div className="character-avatar large">{chosen.emoji}</div><div><b>{chosen.name}</b><small>{chosen.kind} · {chosen.tone}</small></div><span className="character-private">Saved locally · not encrypted</span></header>
   <div className="character-bio">{chosen.bio}</div>
   <div className="character-messages">{messages.length===0&&<div className="character-empty"><Sparkles/><h3>Say hello to {chosen.name}</h3><p>Your character responds in their own personality. Standard character chats are stored locally without encryption; use Private Mode for encrypted conversations.</p></div>}
    {messages.map((m,i)=><div key={i} className={"character-bubble "+m.role}><span>{m.role==="user"?"YOU":chosen.name.toUpperCase()}</span><p>{m.content}</p>{m.role==="assistant"&&<button onClick={()=>speak(m.content)}><Volume2 size={14}/> Listen</button>}</div>)}
    {busy&&<div className="character-bubble assistant"><Loader2 className="spin"/> {chosen.name} is typing…</div>}
   </div>
   <div className="character-actions"><button className="character-secondary" onClick={selfie} disabled={photoBusy}>{photoBusy?<Loader2 className="spin"/>:<Camera size={16}/>} Send me a selfie</button><button className="character-secondary" onClick={()=>{update([]);setPhoto("");}}><RefreshCw size={15}/> Clear this chat</button></div>
   {photo&&<div className="character-photo"><img src={photo} alt={chosen.name+" generated selfie"}/><p>{chosen.name}: "Thought I'd share this with you 😊"</p></div>}
   <div className="character-compose"><textarea value={draft} onChange={e=>setDraft(e.target.value)} placeholder={"Message "+chosen.name+"…"} onKeyDown={e=>{if(e.key==="Enter"&&!e.shiftKey){e.preventDefault();send();}}}/><button onClick={send} disabled={busy||!draft.trim()}><Send size={17}/></button></div>
   {error&&<div className="error-banner">{error}<button onClick={()=>setError("")}>×</button></div>}
   {!getConfig().key&&<p className="character-hint">AI provider not configured. Open Settings and add a supported API key. Photo generation currently requires OpenAI API access and may cost money.</p>}
  </section>
 </div>;
}
