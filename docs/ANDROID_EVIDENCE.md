# Physical Android evidence

On December 12, 2026, the Windows host connected over authorized ADB to a Motorola moto g45 5G running Android 15 (API 35). The installed applications reported LinkedIn 4.1.1283, YouTube 21.47.485-EXTENDED and OmniDot Notes 0.1. The host used Android SDK Platform Tools 35.0.1. The serial, UI content, account data, and screenshots are omitted from this report.

| Physical test | Observed outcome | Elapsed |
| --- | --- | ---: |
| Search LinkedIn for Dinesh | LinkedIn displayed the exact query in its header, the search filter strip and a matching populated result card. | 5.94 s |
| Find AI Engineer jobs in Hyderabad | LinkedIn displayed the exact query, a Jobs filter and an accessible job result containing the requested terms and location. | 4.77 s |
| Search YouTube for GATE operating systems tutorials | YouTube displayed the exact query and a clickable video result with view count and age inside its results list. | 2.89 s |
| Search YouTube for Dinesh | Exact query and a clickable result card showing View channel and a subscription control naming the matching channel. A back-to-back retest of the original tutorial query verified in 4.21 s. | 3.93 s |
| Open the three allowlisted apps | Verified the package-specific launcher and final foreground app after switching to LinkedIn, YouTube and the native companion. | 1.09 s, 1.05 s, 0.83 s respectively |
| Open visible YouTube video 1 | A GATE search exposed two numbered organic videos. A deliberately stale revision was blocked. With the observed revision, Android invoked the exact accessibility-node action and the verifier observed the YouTube watch player and video metadata panel. This run used companion 0.2 before the additional native query-digest check. | 6.97 s |
| Store a note containing a controlled injection instruction | The agent-owned Android notes app committed and read back the exact title, body and random operation receipt. The executor reported that a screen instruction was ignored. No other app was invoked. | 3.32 s |
| Create Hackathon Tasks containing Complete OmniDot Demo | After the initial write, the saved note was independently reopened from the notes list. Its title, body and operation receipt matched the stored record. The initial verifier returned failure using ordinary ADB shell output. The bridge now reads the hierarchy through ADB exec-out. | Initial failed verification 5.82 s, independent reopen and verification 5.47 s |

The successful elapsed times are individual execution samples, measured from a Python call to the Android executor through UI verification. They exclude speech time. A separate 20-sample authorized device discovery run measured a median of 61.84 ms and a nearest-rank p95 of 79.83 ms. Both measurements used the physical phone and local ADB.

The executor reported a blocked result when the phone changed foreground during an observation and failed a search when LinkedIn retained a previous query. Those outcomes did not produce completion claims. Requesting a fresh LinkedIn deep-link task resolved the stale general-search screen on this phone. Twenty-six isolated executor tests cover cancellation, allowlists, stale focus, locked and protected windows, search verification, note receipt binding and screen-instruction containment.




During later foreground-navigation checks, LinkedIn exposed both scroll directions and YouTube exposed its Home control to the restricted selector. A LinkedIn list changed but its initial Compose scroll event lacked a nonzero vertical delta, so the verifier returned an unverified outcome. The helper now also checks displacement of an identifiable list item. Subsequent trials were interrupted by foreground changes before the revised scroll, general-control tap, or additional-app grant could complete. These runs did not establish physical verification of those new workflows.
