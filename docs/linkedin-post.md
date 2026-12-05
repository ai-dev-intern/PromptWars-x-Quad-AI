A scam call can make a perfectly reasonable person feel like they have no time to think.

That was the question I kept coming back to while building SAFE Layer for PromptWars × Quad Bengaluru. What can an Android app do in the few seconds between a suspicious claim and someone deciding to act on it?

The digital-arrest demo follows that moment. A protected user sees a suspicious call, checks what the caller said, and shares a short incident summary with a primary guardian. If nobody acknowledges it within 30 seconds, the secondary guardian gets the alert. A guardian can review the incident and prepare an editable cybercrime report draft.

One design decision mattered more than I expected. Android controls the cellular call screen and access to call audio, so the demo pairs native call screening with a synthetic recording the user chooses to play. Local rules work without an account. A configured build can send consented evidence to Gemini, and Firebase handles shared guardian incidents.

━━━━━━━━━━━━━━━━━━

Building both sides of that interaction changed what I think a fraud warning should do. A risk score can help someone pause. A clear way to reach a trusted person gives them somewhere to go next.

I’d like to learn what feels easiest to use under pressure. If a suspicious caller were rushing you, what would you want your phone to show first?

Android demo and checksum
https://github.com/ai-dev-intern/PromptWars-x-Quad-AI/releases/tag/v0.1.0-demo

Source and demo instructions
https://github.com/ai-dev-intern/PromptWars-x-Quad-AI

#PromptWars #AndroidDevelopment #CyberSafety #GeminiAI #Hackathon
