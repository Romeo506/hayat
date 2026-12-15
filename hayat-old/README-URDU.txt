HAYAT v2.9  (camera se dikhana, code copy, Urdu-sunne ka fix, ek aur behtar awaaz)
- CAMERA: Home par "📷 Camera" card ya "+" > "Camera se dikhao". Live preview khulti hai, beech ka button dabayein — tasveer le li jati hai aur Home chat mein hi poochein "yeh kya hai?" ya "iska rang kya hai?" — HAYAT dekh kar jawab deti hai. Yeh ek-ek tasveer dekh kar batati hai (musalsal live video nahi, har baar ek click).
- CODE COPY: ab jawab mein code ho to alag box mein, saaf font mein aata hai, neeche "📋 Copy" button ke sath — seedha copy ho jata hai.
- URDU SUNNE KA ASAL FIX: Awaaz se bolte waqt phone pehle Urdu script mein likh raha tha, jo bohat se commands (emergency, yaad rakho, link do, scroll karo...) ko samajhne mein masla banata tha. Ab (1) default recognizer Roman mein likhta hai, aur (2) jo Urdu script phir bhi aaye, usay bhi commands ke liye khud Roman mein badal leti hai — dono taraf se fix.
- AWAAZ: ladki ki awaaz ke liye ek aur muft, achi (Hindi "Aditi") awaaz shamil ki hai — agar pehli koshish na chale to yeh khud try hoti hai, kisi setting ki zaroorat nahi.
- APPS: ChatGPT/Gemini jaisi apps pehle se "App kholo aur likho..." se chalti hain; naye apps automatically installed apps ki list mein dhoondh li jati hain, har ek ka naam alag se likhna zaroori nahi.

HAYAT v2.8  (emergency SOS kaam kar rahi hai, ek chhoti lekin zaroori fix)
- EMERGENCY ASLI MEIN KAAM KARTI HAI: Setup > Emergency mein apne bharosemand ka number save karein aur Location + SMS permission on karein. Ab "emergency" ya "madad karo" bolte hi (bina AI ke, foran) us number par SMS khud chala jata hai (location ke link ke saath) aur WhatsApp bhi khul jata hai text ke saath.
- FIX: Setup ka Emergency card ek function maang raha tha jo maujood nahi thi — isi wajah se shayad is hisse mein build/crash ka khatra tha, ab theek hai.
- CHATGPT jaisi apps: "ChatGPT kholo aur likho ..." pehle se chalta hai (jo bhi app screen khol kar type-aur-send kare), ab ChatGPT, Gemini, Spotify, Netflix, Daraz, JazzCash, Easypaisa jaise mashhoor apps bhi foran (bina dhoonde) khulte hain.
- Dhyan rahe: pichli baar maine ek alag ban rahi zip ko "alag chhod diya" kaha tha — dekha to woh pehle se hi is project mein jur chuki thi (Memory, behtar awaaz, offline jawab sab maujood hain). Galat bataya tha, maazrat.

HAYAT v2.7  (behtar awaaz, yaad rakhna)
- AWAAZ SAAF: pehle Roman Urdu text ko English (India) awaaz parhti thi, isliye lafz toot-foot ho kar ajeeb lagte the. Ab usi text ko Hindi (India) awaaz parhti hai, jo Urdu ke bohat qareeb bolti hai aur zyada tar phones mein pehle se maujood hoti hai — awaaz foran saaf honi chahiye. Agar phone mein Hindi voice na ho, Settings > Text-to-speech > Google > Install voice data mein se "Hindi (India)" download kar lein (bilkul muft).
- YAAD RAKHNA: "yaad rakho ke ..." bolte hi, bina AI ke, foran yaad ho jata hai. "Mujhe kya yaad hai" poochne par sab bata deti hai. Setup mein har yaad ke saath ✕ (hatane ka) button aur khud se likh kar yaad karwane ka box bhi hai.

HAYAT FIX UPDATE
- Setup mein AI keys section default khula hai: Groq, Cerebras, Gemini aur OpenRouter.
- Gemini key se supported model/account par image generation aur Gemini natural voice bhi try hoti hai.
- Chat ke critical path se live model-list request hata di hai; known fast models pehle try honge. Is se pehle jawab ka wait kam hona chahiye.
- Tasveer ke liye Gemini image model fallbacks add kiye. Agar API key par image generation allowed na ho ya free image server unavailable ho to image phir bhi fail ho sakti hai.

HAYAT v3.0  (Home par photo, natural awaaz, yaadein, offline, lock, naya design)
- YOUTUBE / APP KHOLNA: "hello Hayat youtube open karo", "YouTube open", "یوٹیوب اوپن کرو" ab sab chalte hain ("hello/hi" app ke naam mein nahi ghusta).
- LINK: "movie box app ka link do" jaise jumle ab seedha asli link dhoondte hain (AI ke bagair) aur link par dabane se khul jata hai. Lambi wazahat khud hata di jati hai.
- PHOTO GENERATOR HOME PAR: Studio tab hata diya. Home par "+" > Image banao ya dock ka 🎨 dabayein: prompt likhein, image chat mein hi ban jati hai. Upar Khara / Square / Chora, Normal / Full HD / 4K aur Style ke chips. Image ke neeche: Share, Edit, Dobara, aur size/quality badal kar dobara banana. Ya bolein: "isko 4k karo", "square kar do", "dobara banao".
- NATURAL AWAAZ: Gemini key ho to Gemini ki awaaz, warna muft online awaaz; na chale to phone ki awaaz. Setup > Natural awaaz mein on/off aur test.
- YAADEIN: "mujhe biryani pasand hai", "mujhe shor pasand nahi", "mera naam Ali hai" khud yaad hota hai (bina net ke bhi), AI ko bhi bheja jata hai, Setup > Yaadein mein dekhein / mitayein / khud add karein. Chat bhi app band hone ke baad wapas milti hai.
- OFFLINE MODE: net na ho to call, app, torch, alarm, notes, waqt/tarikh/battery, hisaab, latifa, shayari, purane jawab. Upar "Offline" nishan.
- SECURITY: Setup > Security: App Lock (PIN + phone ka fingerprint), galat PIN par wait barhta hai, lock on ho to background awaaz se call/WhatsApp sirf haal hi mein unlock ke baad, screenshot block (optional), backup band.
- NAYA DESIGN: naye rang (Midnight, Ocean, Rose, Emerald, Ember), naya Setup aur Rabta page.
- FREE AI: jaldi fail hone par ek baar dobara koshish. Pakka tez jawab ke liye Setup mein free Groq key lagayein.

HAYAT v2.6  (tez free AI, asli links, photo attach, dost mode notification)
- TEZ: free AI (Pollinations) ab ek sath 2-3 models ko bheja jata hai, jo pehle jawab de wohi use hota hai. Ek model ki limit lagay to doosra foran kaam karta hai. Guarantee nahi ke hamesha fast ho (free public service hai), lekin ab kaafi behtar.
- ASLI LINKS: "HAYAT ki website ka link do", "is app ka link bhejo" ab DuckDuckGo se seedha, bina AI ke, asli link laata hai — koi bana hua link nahi milta.
- PHOTO ATTACH: Home par "+" > "📎 Photo attach karo". Photo chunte hi Home ki chat mein hi likh dein kya karna hai ("isko anime bana do", "background beach kar do") — nayi tasveer chat mein hi dikh jaati hai aur khud gallery (Pictures/HAYAT) mein save ho jaati hai. Studio tab alag se bhi mojood hai, zaroori nahi.
- IMAGE QUALITY: free image tool mein "masterpiece, best quality, highly detailed" khud juड़ jata hai, behtar result ke liye.
- DOST WALA MODE: ab zyada jald (15 min khamoshi) aur zyada asaan shuru hota hai, sehat/sona-jagna bhi poochta hai, aur agar app band ho to ek asli notification bhi aati hai taake pata chale HAYAT ne baat ki.
- Jo cheezein nahi badlin: HAYAT kisi bhi tarah ki hacking (cyber hacking, account/password torna, security bypass karna), chahe "ethical" kaha jaye, nahi sikhayegi — yeh har AI ki tarah is app mein bhi off-limits hai. General cybersecurity career info ya bachao (safety) ki baatein zaroor kar sakti hai.

HAYAT v2.5  (bina key ke chalne wala, video character, naya Studio, naya mic)
- BINA KEY: ab AI key lagana zaroori nahi. Key na ho to free AI (Pollinations) khud chalta hai: chat, screen control, rate report, screenshot samajhna. Apni key Setup > Advanced mein lagayein to aur tez.
- VIDEO CHARACTER: ladki aur ladke ke Full HD video loop (muskurana, bolna, chashma theek karna) poori screen par chalte hain. Awaaz nahi, seamless loop. Apni video: Setup > Character, file ka naam mein idle/talking likhein.
- COMMENT / LIKE BINA AI: "is reel par comment karo afsos", "Instagram kholo, pehli post par comment karo good". Pehle seedha comment ka button dhoondh kar dabata hai, na mile to AI.
- STUDIO (image banana): Home par "+" dabayein > Image banao / Photo edit. Bilkul free (Pollinations, phir AI Horde queue). Style (Anime, Realistic, 3D, Cinematic, Logo, Poster, Pixel), size, Normal / Full HD / 4K, Gallery mein save (Pictures/HAYAT), Share, Prompt copy, Dobara. Banayi hui image avatar mein nahi lagti.
- "+" MENU: Deep research ka button ab "+" ke andar hai (chalu ho to chhota "Deep" nishan dikhta hai).
- NAYA MIC: Gemini Live jaisa ghoomta rangeen gola, saans leta hai, sunte waqt bars lehrate hain, likhne par send ka teer.

HAYAT v2.4  (aap ki photos, Studio, rate report, WhatsApp call)
- CHARACTER: purana cartoon hata diya. Ladki ke liye aap ki gulabi sweater wali anime photo, ladke ke liye safed baalon wali photo (AI se 4 guna bari/saaf ki hui). Poori screen par, halki saans/jhoom ke saath. Jazbe ke hisab se halka rang badalta hai.
- ASLI EXPRESSIONS (hath + chehra): Studio tab > "Ladki/Ladke ki expressions banao". Aap ki photo ko reference bana kar khush, udas, hairan, sochte hue, hath hilata hua... 11 tasveeren banti hain aur awaaz/jazbe ke hisab se sahi waqt par badalti hain. Gemini image model chahiye (app ki key se).
- STUDIO: prompt likh kar image banayein (Khara/Square/Chora), ya apni photo chun kar likhein kya badalna hai. Gallery (Pictures/HAYAT) mein save, share, ya "Ladki/Ladke ka chehra banao". Chat mein bhi: "image banao: barish mein anime ladki".
- RATE / MALOOMAT: "graphics card ka rate Pakistan mein kya hai" ya "aaj ki news / dollar / petrol" par HAYAT web search kar ke saaf report banati hai (qeemat PKR mein, kahan se kharidein, dhyan rakhein, sifarish). Report ab chhapi hui card ki shakal mein, copy/share ke saath.
- WHATSAPP CALL: "Salman Khan ko WhatsApp par call karo" (video bhi) ab WhatsApp ki apni call lagati hai, normal call nahi. Contacts permission chahiye.
- INSTAGRAM + COMMENT: "Instagram kholo, pehli post par comment karo good" ek hi jumle mein.
- ZUBAAN: jawab ab hamesha Roman Urdu mein (jaise aap likhte hain), chahe voice se Urdu script aaye. Setup mein switch se Urdu script bhi mil sakti hai.
- SETUP: AI keys "Advanced" mein chhup gayi (app ki apni key chalti hai). Naya "Log" card: jawab na aaye to wajah wahan likhi hoti hai.
- KABHI KHAMOSH NAHI: AI ka jawab khali ya der se aaye to ab saaf likha aata hai.

HAYAT v2.3  (naya look, Reels scroll, asli anime chehra)
- NAYA LOOK: Home par poori screen par character (aap ki photo jaisa), neeche shishe jaisi (glass) chat, 4 cards (Chat, Voice, YouTube, Settings). Character dabane se sirf chehra / chat badalta hai.
- ASLI ANIME CHEHRA: Setup > Character. Apni 4K / Full HD tasveeren ya video ek ZIP mein chunein, ya https link se download karein. Image tool ke liye 11 mood ke tayar prompts "Copy" button se mil jate hain. Built-in chehra sirf placeholder hai.
- REELS SCROLL: "Instagram mein reels scroll karo" ya "reels scroll karo 10 second" (har N second baad agli reel). Rokne ke liye "ruk jao" bolein ya logo dabayein. Bina AI ke, foran chalta hai. "neeche scroll karo" ek baar scroll karta hai.
- SCREEN KE SAWAL: "kaun si reel chal rahi hai" jaise sawal mein ab screenshot AI ko dikhaya jata hai (Android 11+, Accessibility on). Text na mile to bhi screenshot use hota hai.
- GHALAT ACTION: "kar do" jaise chhote jumle par pichla kaam dobara nahi chalta.
- TEZ JAWAB: bolna pehle shuru hota hai, screen-control ke qadam tez hain, aur kaam adhoora rahe to awaaz mein bata deti hai.
- NAYA ICON: chamakta ring + H + dil ki dharkan, Android 13 ke themed icon ke saath.

HAYAT v2.2  (ladki/ladka, zinda chehra, comment, torch, dost)
- LADKI / LADKA: Setup > "Character" mein chunein. Awaaz (pitch aur voice), jawab ki zubaan (rahi/raha) aur Chat par chehra badal jata hai. Ladki = ladki ka chehra, Ladka = safed baalon wala ladka.
- ZINDA CHEHRA: Chat ke upar chehra palak jhapakta hai, saans leta hai, bolte waqt hont hilte hain, sunte waqt sar jhukta hai, sochte waqt haath thori par aata hai. Jazbe: khush, udas, hairan, ghussa, sharm, hansna, haath hilana (jawab ke alfaaz se khud pehchanta hai).
- ASLI (REALISTIC / 8K) CHEHRA: Setup > Character > "Tasveer / video chunein". Apni realistic tasveeren ya chhoti video clips chunein. File ke naam mein mood likhein: happy, talking, listening, thinking, surprised, sad, angry, blushing, laughing, waving, idle (misal: talking_1.png, talking_2.png, happy.mp4). Bolte waqt talking ki kai tasveeren tezi se badalti hain; video ho to loop chalti hai. Badi file ka koi masla nahi.
- SCREEN: HAYAT ab apni screen nahi parhti. "Meri screen par kya hai" kehne par woh khud peeche hat kar neeche wali app ki screen parhti hai.
- COMMENT / LIKE: "isko comment karo good" ya "اس کو کمنٹ کرو گڈ", "like bhi karo" seedha chalte hain (AI ka intezar nahi). Facebook/Instagram/YouTube mein khud comment box kholti hai, likhti hai aur Post dabati hai. Accessibility on honi chahiye.
- TORCH: "torch on karo" / "لائٹ آن کر دو" / "torch band". Awaaz: "awaaz barha" / "awaaz kam".
- WHATSAPP BUSINESS: button hata diya. Ab normal WhatsApp chalta hai (Business sirf tab jab normal install na ho).
- DOST WALA MODE: kaafi der khamosh rahen to HAYAT khud hal chal poochti hai, ghar walon aur doston ka poochti hai, mood theek karne ki koshish karti hai (raat 11 se subah 9 tak nahi). Setup mein band kar sakte hain.

HAYAT v2.1  (aap ke sab masle)
- CONTACT NAHI MILA: ab naam "awaaz" se match hota hai. Ibrahim = ابراہیم = Abraham, Muzammil = مزمل, Sulaiman = سلیمان, Hamid Khan = حمید خان. Do milte julte naam hon to list aati hai (poora number ke aakhri 4 hindson ke saath), 1 ya 2 bolein ya dabayen.
- "X ka number Y ko bhejo": ab asli number contacts se nikal kar WhatsApp par bhejti hai, "X ka number" likha hua nahi.
- WHATSAPP BUSINESS: Business wali app pehchani jati hai aur usi mein message/screenshot jata hai.
- SCREEN CONTROL: Instagram / Facebook / YouTube mein "pehli post par comment karo", "Friends kholo", video chalana, scroll, like. Screen padh kar tap/type karti hai (Accessibility on honi chahiye). Rokne ke liye logo ya bubble dabayen.
- YOUTUBE: search kholne ke baad khud pehla video chalati hai.
- WEB SEARCH: "wallpaper dhoondo", "image search" jaise kaam ab Google (images) mein khulte hain, "app nahi mila" nahi aata.
- SCREENSHOT: "abhi liya hua screenshot X ko bhejo" (Photos permission chahiye).
- ZUBAAN: jawab poora Urdu script ya poora Roman, aadha aadha nahi.
- BACKGROUND "TUN TUN": offline Urdu recognizer na hone par yeh har 0.3 second dobara shuru hota tha. Ab wo band karke online chalta hai aur ghalti par rukne ka waqt barhta hai. Beep ko khamosh karne ka tareeqa bhi zyada mazboot.
- BUBBLE ✕: kheenchte hi ✕ nazar aata hai, aur screen ke neeche ke 20% mein chhodne par bhi band ho jata hai.

HAYAT v2.0  (naya interface + naya logo + deep research)
- NAYA LOGO: "H" jis ke beech dil ki dharkan (pulse). App icon, notification icon aur app ke andar ka logo sab naya. Logo bolte/sunte waqt dharakta hai.
- NAYA INTERFACE: Aurora theme (default), floating nav bar, khali chat par bara logo aur example, assistant ke jawab ke saath chhota logo, neeche naya input dock jis mein "🔎 Deep" ka button hai (dabayen to agla topic gehri research hoga).
- DEEP RESEARCH: sawal ko 4-5 hisson mein toda jata hai, internet (DuckDuckGo + Wikipedia) par dhoonda jata hai, 8-10 websites parhi jati hain, aur sources ke saath report likhi jati hai ([1], [2] ke hawale). Live batati rehti hai kaha tak pahunchi. Agar yeh raasta na chale to purani web-search research khud chal jati hai.
- MODEL KA MASLA KHATAM: Groq aur Gemini se abhi ki live model list li jati hai aur chalta hua sab se naya/tez model khud chuna jata hai. Purane model band hone par ab app nahi rukti.

HAYAT v1.2  (limit aur speed)
- Groq ke model ki limit poori ho (429) to gpt-oss-120b par jati hai (uski alag limit). Phir Cerebras, phir Gemini.
- Cerebras (optional extra): free mein roz ~1M tokens. Control page par key lagayein. Key "csk-" se shuru hoti hai, "Key copy kar li" button isay bhi pehchanta hai.
- Research: pehle Groq (tez), phir Gemini. Dono ki limit khatam ho to AI ke apne ilm se report (⚠ ke nishan ke saath, sources ke bagair).
- Research cache: wahi topic dobara pooche to foran, bina limit kharch kiye. Naya chahiye to: "research karo: naya <topic>".
- Chat history chhoti (8 messages) taake kam tokens lagen.

HAYAT v1.1  (ZAROORI FIX)
- Groq ne llama-3.1-8b-instant 16 Aug 2026 ko band kar diya, isi liye "Groq: model nahi mila" aata tha. Ab Groq ka default model openai/gpt-oss-20b hai, aur agar koi model band ho to app khud agla chalta hua model try karti hai. Control page par "Groq model" ka box bhi hai.
- Gemini ka default ab gemini-3.5-flash-lite hai (2.5 wale naye accounts ke liye band/limit hain). 404/403 par khud gemini-3.8-flash aur phir purana try karti hai.

HAYAT v1.0
- KEY KA JHANJAT KHATAM: Groq se key banayein > copy karein > HAYAT Control page par "Key copy kar li? Yahan dabayein" dabayein. App khud pehchan kar sahi jagah lagati hai (Groq, Gemini, OpenRouter) aur test bhi chala deti hai.
- Har jawab ke baad upar likha aata hai kaun si service ne kitni der mein pehla lafz diya (⚡ Groq • pehla lafz 0.7 second).
- APNI NIJEE APK (key typing se bilkul chutkara): private GitHub repo mein Settings > Secrets > Actions mein secret GROQ_KEY (aur chahein to GEMINI_KEY) lagayein. Phir APK banane par key built-in hogi. WARNING: aisi APK kisi aur ko mat dein, key nikaali ja sakti hai. Public ke liye secrets na lagayein.

HAYAT v0.9
- "Person safety" wala ghalat jawab theek: OpenRouter ka "openrouter/free" safety-filter model chun leta tha. Ab OpenRouter tab chalta hai jab aap model ka naam khud likhein. Khali ho to band.
- Call: "03078978183 isko call karo", "Ali ko call karo", "dobara call karo", Urdu script mein bhi. Bina AI ke foran, aur bina poochhe call lagti hai (Phone permission on ho).
- Jo AI service busy/limit par ho, usay kuch der chhod kar agli par jata hai, taake intezar kam ho.
- Control page par "Keys ka test": batata hai kaun si service chal rahi hai aur kaun si nahi, aur kyun.
- Awaaz: list se chunein (peeche bhi ja sakte hain), har ek par dabate hi sample sunayi deta hai.
- Chat page: chhota orb upar, zyada jagah chat ke liye.

HAYAT v0.8
- RESEARCH MODE: bolein ya likhein "research karo: <topic>" (ya "<topic> par research karo"). HAYAT web search se report banati hai: Khulasa, Ahem points, Faide, Nuqsaan, Nateeja aur Sources. Awaaz sirf chhota khulasa bolti hai. Report ke neeche Copy / Share buttons aate hain.
- Gemini key ho to Google Search se, warna Groq (compound) se. Dono ki free limit hoti hai.
- Zaroori cheezon (sehat, paisa, qanoon) mein sources khud check karein.

HAYAT v0.7
- Security: screen ka text AI ko jane se pehle lambay numbers/OTP "[hidden]" ho jate hain (password wali jagah pehle se skip). Screen padhne ke baad call/WhatsApp hamesha pooch kar hota hai. AI ko hidayat hai ke screen ke andar likhe hukm na maane.
- Pashto (پښتو) bolne ki zubaan mein add. Agar phone mein Pashto speech/awaaz na ho to jawab sirf likha hua aata hai.
- Signed release APK (optional): neeche dekhein.

SIGNED APK (PRIVATE repo mein, ek baar)
1. Repo PRIVATE rakhein (Settings > General > Danger Zone > Change visibility). Privacy policy ke liye alag chhoti PUBLIC repo ya apni website use karein.
2. Actions > "Make Keystore" > Run workflow. Complete hone par us run ke log kholein.
3. Log mein 2 cheezein milengi: KEYSTORE_PASSWORD aur KEYSTORE_B64 (ek lambi line). Dono copy karein.
4. Settings > Secrets and variables > Actions > New repository secret: naam KEYSTORE_PASSWORD (value password) aur KEYSTORE_B64 (value lambi line).
5. Phir us run ke logs delete kar dein (run > ... > Delete all logs).
6. Ab har build signed hogi. Pehli baar debug APK uninstall karni paregi (signature alag hai), is se app ka data/keys mit jate hain.
Secrets na hon to purani tarah debug APK banti rahegi.

HAYAT v0.6
- Upar ke YouTube/WhatsApp/Lock/Code buttons hata diye. Ab sab kuch bol kar ya likh kar hota hai.
- Naya design: bara orb, naye chat bubbles, naye rang. Control page par 4 themes (Gulaabi, Samundar, Raat, Sabz).
- Awaaz: ladki jaisi, high-quality awaaz pehle chuni jati hai, halki naram raftaar. Zyada insaani awaaz ke liye Control page par Text-to-speech settings se Google ki voice data install karein.

HAYAT v0.5

NAYA IS VERSION MEIN
- AI router: Groq (sab se tez) -> Gemini -> OpenRouter. Ek ki limit poori ho to agla khud chalta hai.
- Har user apni free key Control page par ek baar dalta hai. App mein koi key chhupi nahi hoti (public release ke liye mehfooz).
- "Screen dekho" button hata diya. Bolein "meri screen par kya hai" to Accessibility on hone par khud dekhegi.
- Zyada offline commands (AI ke bagair foran): YouTube chalao, X ko call karo, phone lock karo, <app> kholo, wapas, home.
- Sab mulkon ke liye: bolne ki zubaan "auto" (phone ki bhasha), Urdu, English, Hindi, Arabic, Bengali.
- Rabta page par Privacy section. docs/index.html privacy policy ka page hai.

KEY KAISE LAGAYEIN
1. Control page > "Groq key banayein" > sign up > Create API Key > copy.
2. Control page mein paste karein > Save. Bas.

PRIVACY POLICY ONLINE LAGANA
1. GitHub repo > Settings > Pages > Branch: main, Folder: /docs > Save.
2. Link milega: https://AAPKA-NAAM.github.io/REPO-NAAM/
3. Config.kt mein PRIVACY_URL mein woh link likh dein. Phir Rabta page par "Privacy Policy" button aa jayega.

RESTRICTED SETTING (Android 13+)
Phone Settings > Apps > HAYAT > teen nuqte (⋮) > Allow restricted settings. Phir Accessibility mein HAYAT Screen on karein.

APK BANANA
GitHub > Actions > Build APK > Artifacts > HAYAT-debug-apk.
