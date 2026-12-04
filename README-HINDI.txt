SK DIGITAL CYBER CAFE — OFFICIAL DEPLOYMENT NOTES

मुख्य और सार्वजनिक वेबसाइट:
https://skdigi.pages.dev/

Deployment:
- सभी वेबसाइट बदलाव GitHub के main branch में करें।
- main पर बदलाव सेव होने के बाद Cloudflare Pages workflow अपने-आप deploy करता है।
- Cloudflare Pages project: skdigi
- Customer, Admin, Staff और Special Staff के पेज इसी Pages वेबसाइट पर चलते हैं।
- Cloudflare Worker workflow भी सक्रिय है। Worker का /api/visitor endpoint वेबसाइट के Visitor/Login Monitor के लिए उपयोग होता है।
- Worker endpoint को मुख्य वेबसाइट लिंक की जगह साझा न करें।
- Pages और Worker deployment की स्थिति GitHub → Actions में देखें।

SECURITY:
1. Supabase Secret / service_role key कभी भी वेबसाइट के HTML/JavaScript में न डालें।
2. केवल Supabase publishable key frontend में इस्तेमाल करें।
3. Supabase Storage buckets private रखें और RLS policies चालू रखें।
4. Admin, Staff, Special Staff और Customer access को उनके role और ownership के अनुसार सीमित रखें।
5. Live बदलाव के बाद login, application, document upload/download, chat और dashboard flows जाँचें।
6. Daily source backup और encrypted Supabase backup workflows जारी रखें।
7. Production restore केवल One-Click Restore workflow के approved safe commit से करें।

BACKUP:
- Website source backup प्रतिदिन बनता है और 90 दिनों तक रखा जाता है।
- Encrypted Supabase backup में database, Auth schema और Storage files शामिल होते हैं; artifact 90 दिनों तक रखा जाता है।
- Restore workflow production में बदलाव करता है; इसे केवल स्पष्ट आवश्यकता और सही commit की पुष्टि के बाद चलाएँ।

यह README deployment और सुरक्षा निर्देश देता है। इसे बदलने से वेबसाइट या ग्राहक डेटा प्रभावित नहीं होता।
