"""Offline action classification for an operator-supplied command. No tools."""

import json
import os
import re
import subprocess
from pathlib import Path

CHOICES = ("search_linkedin", "search_jobs", "search_youtube", "create_note", "clarify")
DIR = Path(__file__).resolve().parents[1] / ".local" / "fallback"


KEYWORDS = {
    "search_linkedin": r"\b(linkedin|profiles?|people)\b",
    "search_jobs": r"\b(jobs?|vacanc(?:y|ies)|careers?)\b",
    "search_youtube": r"\b(youtube|videos?)\b",
    "create_note": r"\bnotes?\b",
}


def grounded(action, command):
    return action in KEYWORDS and re.search(KEYWORDS[action], command, re.I) is not None


def classify(command):
    if not isinstance(command, str) or not 1 <= len(command.strip()) <= 240:
        return "clarify"
    exe = DIR / ("llama-completion.exe" if os.name == "nt" else "llama-completion")
    model = DIR / "Qwen3-0.6B-Q4_K_M.gguf"
    prompt = (
        "<|im_start|>system\nChoose exactly one action. For unsupported or ambiguous requests choose clarify. "
        "search_linkedin searches people, search_jobs finds jobs, search_youtube finds videos, create_note saves a note."
        "<|im_end|>\n<|im_start|>user\n"
        + json.dumps(command)
        + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
    )
    schema = {
        "type": "object",
        "properties": {"action": {"type": "string", "enum": list(CHOICES)}},
        "required": ["action"],
        "additionalProperties": False,
    }
    environment = {
        k: v
        for k, v in os.environ.items()
        if k.upper()
        in ("SYSTEMROOT", "WINDIR", "TEMP", "TMP", "PATH", "NUMBER_OF_PROCESSORS")
    }
    try:
        result = subprocess.run(
            [
                str(exe),
                "-m",
                str(model),
                "-c",
                "512",
                "-t",
                "3",
                "-n",
                "32",
                "--temp",
                "0",
                "--offline",
                "--no-warmup",
                "--no-display-prompt",
                "--no-conversation",
                "-ngl",
                "0",
                "--json-schema",
                json.dumps(schema),
                "-p",
                prompt,
            ],
            stdin=subprocess.DEVNULL,
            capture_output=True,
            env=environment,
            timeout=25,
            check=True,
        )
        decoder = json.JSONDecoder()
        data, end = decoder.raw_decode(result.stdout.decode().strip())
        suffix = result.stdout.decode().strip()[end:].strip()
        if (
            suffix in ("", "[end of text]")
            and set(data) == {"action"}
            and data["action"] in CHOICES
        ):
            return data["action"] if grounded(data["action"], command) else "clarify"
    except (ValueError, TypeError, OSError, subprocess.SubprocessError):
        pass
    return "clarify"


if __name__ == "__main__":
    import argparse

    parser = argparse.ArgumentParser(description="Classify one offline user request")
    parser.add_argument("command")
    print(
        json.dumps(
            {
                "action": classify(parser.parse_args().command),
                "source": "UNTRUSTED_MODEL_OUTPUT",
            }
        )
    )
