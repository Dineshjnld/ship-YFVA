# Instructions for IDE agents

Read [SETUP.md](SETUP.md) first. Follow its platform commands and run the local checks while a phone or provider account is unavailable. Report dashboard startup, voice connection, phone enrollment, and verified actions separately.

- Guide the owner through USB authorization and Android microphone and overlay permissions on the device.
- Keep provider keys, signing keys, enrollment data and local state outside Git and chat.
- Preserve device pairing, app grants, explicit tap review and stale-screen checks when editing execution.
- Start with the module map in README.md and [the architecture](docs/ARCHITECTURE.md).

Suggested IDE prompt: “Read AGENTS.md and SETUP.md. Set up OmniDot here, run the local checks, and guide me through steps requiring my own phone or ElevenLabs account.”
