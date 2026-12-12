# Threat model and known boundaries

| Input or failure | Control | Residual risk |
| --- | --- | --- |
| Unpaired caller, guessed code | Server secret, 120-second single-use code, six attempts/minute, expiring lease | Compromise of both pairing channel and workspace can permit proposals |
| Screen instruction, malicious result label | Only fixed actions and sanitized observations leave the executor. Screen content cannot add new operations | Accessibility metadata can be incomplete, change between observations, or supply misleading evidence |
| Modified proposal or replay | Immutable task payload, request digest, operator approval on exact fields, cancellation on replacement | An action already delivered to Android may finish |
| Unexpected app or protected window | Explicit package and window checks, current observation, bounded execution | Vendor window formats and third-party layouts can cause conservative failures |
| Local model error | Fixed JSON schema, independent intent keyword check, operator confirmation, timeout and one process per request | A supported keyword can occur in an unrelated request |
| Stolen operator session | DPAPI at rest on Windows, in-memory console key, loopback operator listener | Malware running as the same OS user can access ADB and decrypted credentials |
| Retention and logs | Coarse audit records, session expiry, no captured screenshots or default raw transcript capture | Android apps and network providers have their own data policies |

Security tests cover session isolation, expiry, capability scope, one-time approvals, request replay, command construction, protected screens, late completion and cancellation. The threat model assumes a trusted laptop and an operator who reviews each exact proposal. The Android app and Android Debug Bridge remain privileged components. Public deployment requires managed HTTPS and workspace-secret configuration. [OWASP prompt injection guidance](https://cheatsheetseries.owasp.org/cheatsheets/LLM_Prompt_Injection_Prevention_Cheat_Sheet.html)
