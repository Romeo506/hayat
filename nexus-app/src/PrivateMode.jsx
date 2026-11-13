import React,{useEffect,useRef,useState} from "react";
import {LockKeyhole,UnlockKeyhole,ShieldCheck,Send,Trash2,Loader2,Volume2,Eye,EyeOff} from "lucide-react";
import {askAI} from "./ai.js";

const STORE="nexus_private_vault_v1";
const enc=new TextEncoder(),dec=new TextDecoder();
const b64=b=>btoa(String.fromCharCode(...new Uint8Array(b)));
const unb64=s=>Uint8Array.from(atob(s),c=>c.charCodeAt(0));
async function derive(pin,salt){
 if(!crypto?.subtle)throw new Error("Secure encryption is not supported in this Android WebView.");
 const material=await crypto.subtle.importKey("raw",enc.encode(pin),"PBKDF2",false,["deriveKey"]);
 return crypto.subtle.deriveKey({name:"PBKDF2",salt,iterations:310000,hash:"SHA-256"},material,{name:"AES-GCM",length:256},false,["encrypt","decrypt"]);
}
async function seal(key,value){
 const iv=crypto.getRandomValues(new Uint8Array(12));
 const data=await crypto.subtle.encrypt({name:"AES-GCM",iv},key,enc.encode(JSON.stringify(value)));
 return {iv:b64(iv),data:b64(data)};
}
async function openSeal(key,box){
 const data=await crypto.subtle.decrypt({name:"AES-GCM",iv:unb64(box.iv)},key,unb64(box.data));
 return JSON.parse(dec.decode(data));
}
export default function PrivateMode(){
 const [pin,setPin]=useState(""),[confirm,setConfirm]=useState(""),[key,setKey]=useState(null),[messages,setMessages]=useState([]),[draft,setDraft]=useState(""),[busy,setBusy]=useState(false),[error,setError]=useState(""),[showPin,setShowPin]=useState(false),[exists,setExists]=useState(!!localStorage.getItem(STORE));
 const bottom=useRef(null);
 const box=()=>{try{return JSON.parse(localStorage.getItem(STORE)||"null")}catch{return null}};
 const persist=async(next,k=key)=>{const encrypted=await seal(k,next);localStorage.setItem(STORE,JSON.stringify({...box(),...encrypted}));};
 const lock=()=>{setKey(null);setMessages([]);setDraft("");setPin("");setConfirm("");setError("");};
 useEffect(()=>{const onVisibility=()=>{if(document.visibilityState==="hidden")lock()};document.addEventListener("visibilitychange",onVisibility);return()=>document.removeEventListener("visibilitychange",onVisibility)},[]);
 useEffect(()=>{bottom.current?.scrollIntoView({behavior:"smooth"})},[messages.length,busy]);
 const setup=async()=>{if(pin.length<6||!/^\d{6,}$/.test(pin)){setError("Kam az kam 6 digits ka PIN rakho.");return;}if(pin!==confirm){setError("PIN match nahi karta.");return;}try{const salt=crypto.getRandomValues(new Uint8Array(16));const k=await derive(pin,salt);const encrypted=await seal(k,[]);localStorage.setItem(STORE,JSON.stringify({salt:b64(salt),...encrypted}));setKey(k);setMessages([]);setExists(true);setPin("");setConfirm("");setError("");}catch(e){setError(e.message||"Vault setup failed.");}};
 const unlock=async()=>{try{const stored=box();if(!stored)throw new Error("Vault data nahi mila.");const k=await derive(pin,unb64(stored.salt));const data=await openSeal(k,stored);setKey(k);setMessages(Array.isArray(data)?data:[]);setPin("");setError("");}catch{setError("PIN ghalat hai ya vault data corrupt hai.");}};
 const send=async()=>{const q=draft.trim();if(!q||busy||!key)return;const next=[...messages,{role:"user",content:q}];setMessages(next);setDraft("");setBusy(true);setError("");try{await persist(next);const answer=await askAI([{role:"system",content:"You are NEXUS Private Mode assistant. Be accurate, helpful and concise. Do not claim messages are processed locally; answer naturally in the user's language."},...next]);const done=[...next,{role:"assistant",content:answer}];setMessages(done);await persist(done);}catch(e){setError(e.message||"Request failed. Your typed message remains in this unlocked session.");}finally{setBusy(false);}};
 const clear=async()=>{if(!key)return;try{await persist([],key);setMessages([]);setError("Private vault chat cleared.");}catch(e){setError(e.message)}};
 const speak=t=>{if(!("speechSynthesis" in window)){setError("Text-to-speech not supported.");return;}window.speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(t);u.rate=1.03;window.speechSynthesis.speak(u)};
 return <div className="private-page"><div className="page-title"><span className="eyebrow">NEXUS / ENCRYPTED VAULT</span><h1>Private Mode</h1><p>PIN-protected, encrypted chat history stored on this device.</p></div>
 {!key?<section className="settings-card private-card"><div className="settings-icon"><LockKeyhole/></div><h2>{exists?"Unlock your private vault":"Create your private vault"}</h2><p>{exists?"Enter your PIN to decrypt and open your private conversations.":"Choose a PIN of at least 6 digits. Your chat history will be encrypted with AES-GCM; your PIN is never stored."}</p><label>VAULT PIN</label><div className="key-input"><input inputMode="numeric" autoComplete="off" type={showPin?"text":"password"} maxLength={12} value={pin} onChange={e=>setPin(e.target.value.replace(/\D/g,""))} placeholder="6-digit PIN"/><button onClick={()=>setShowPin(v=>!v)}>{showPin?<EyeOff size={17}/>:<Eye size={17}/>}</button></div>
 {!exists&&<><label>CONFIRM PIN</label><input className="plain-input" inputMode="numeric" type={showPin?"text":"password"} maxLength={12} value={confirm} onChange={e=>setConfirm(e.target.value.replace(/\D/g,""))} placeholder="Enter PIN again"/></>}
 <button className="primary" onClick={exists?unlock:setup}>{exists?<UnlockKeyhole size={16}/>:<ShieldCheck size={16}/>} {exists?"Unlock vault":"Create encrypted vault"}</button>{error&&<div className="error-banner">{error}</div>}</section>
 :<><section className="private-toolbar"><div><ShieldCheck size={18}/><span>Vault unlocked · AES-256-GCM encryption</span></div><button className="character-secondary" onClick={lock}><LockKeyhole size={15}/> Lock now</button></section><section className="chat-panel private-chat">{messages.length===0&&<div className="empty-state"><LockKeyhole size={28}/><h2>Your private conversation</h2><p>Messages saved here are encrypted on this device.</p></div>}{messages.map((m,i)=><div key={i} className={"message "+m.role}><b>{m.role==="user"?"YOU":"NEXUS"}</b><p>{m.content}</p>{m.role==="assistant"&&<button className="tool-chip" onClick={()=>speak(m.content)}><Volume2 size={14}/> Listen</button>}</div>)}{busy&&<div className="message assistant"><Loader2 className="spin"/> NEXUS is thinking…</div>}<div ref={bottom}/></section><section className="composer private-composer"><textarea value={draft} onChange={e=>setDraft(e.target.value)} placeholder="Write a private message…" onKeyDown={e=>{if(e.key==="Enter"&&!e.shiftKey){e.preventDefault();send()}}}/><div className="composer-bottom"><span className="private-note">Encrypted history · lock on app background</span><button className="send" disabled={busy||!draft.trim()} onClick={send}><Send size={17}/></button></div></section><button className="tool-chip" onClick={clear}><Trash2 size={15}/> Clear private conversation</button>{error&&<div className="error-banner">{error}</div>}</>}
 <div className="private-disclaimer"><b>Important privacy limit:</b> Local vault history is encrypted. When you send a message, its text is still transmitted to the AI provider selected in Settings (such as Groq, Gemini or OpenAI) to generate a reply. This is not offline/on-device AI, and the provider's own data policy applies. API keys elsewhere in the app are not protected by this vault.</div></div>;
}
