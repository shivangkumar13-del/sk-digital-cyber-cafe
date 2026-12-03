SK DIGITAL CYBER CAFE — OFFICIAL DEPLOYMENT NOTES

मुख्य और एकमात्र वेबसाइट:
https://skdigi.pages.dev/

IMPORTANT:
- सभी वेबसाइट बदलाव GitHub के main branch में करें।
- main पर बदलाव सेव होने के बाद Cloudflare Pages workflow अपने-आप deploy करता है।
- Cloudflare Pages project का नाम: skdigi
- Customer, Admin, Staff और Special Staff के सभी पेज इसी Pages वेबसाइट पर चलेंगे।
- पुराने workers.dev पते को इस्तेमाल न करें। वह पुराना/सेवानिवृत्त deployment endpoint है।
- पुराने Workers auto-deploy workflow को हटाया गया है ताकि एक ही बदलाव दो अलग Cloudflare सेवाओं पर deploy न हो।
- Pages deployment की स्थिति GitHub → Actions → “Deploy SK Digital Cyber Cafe to Cloudflare Pages” में देखें।

SECURITY:
1. Supabase Secret / service_role key कभी भी वेबसाइट के HTML/JavaScript में न डालें।
2. केवल Supabase publishable/anon key frontend में इस्तेमाल करें।
3. Supabase Storage bucket private रखें और RLS policies चालू रखें।
4. Live site पर बदलाव के बाद Customer, Admin, Staff और Special Staff login/flows जाँचें।
5. Backup workflow और Supabase backup अलग से जारी रखें।

यह README सिर्फ deployment और सुरक्षा के निर्देश देता है। वेबसाइट की application files या user data इससे प्रभावित नहीं होते।
