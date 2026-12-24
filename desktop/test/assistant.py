"""Adds a task to the packaged app the way an AI app would, and checks that it and any others named are there."""
import json, subprocess, sys

program, title, *others = sys.argv[1:]
p = subprocess.Popen([program, "--mcp"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)


def ask(method, **params):
    p.stdin.write((json.dumps({"jsonrpc": "2.0", "id": 1, "method": method, "params": params}) + "\n").encode())
    p.stdin.flush()
    line = p.stdout.readline()
    print(line)
    return json.loads(line)["result"]


assert ask("initialize", protocolVersion="2025-06-18")["serverInfo"]["name"] == "uphill"
assert len(ask("tools/list")["tools"]) == 6
reply = ask("tools/call", name="add_task", arguments={"title": title + " \u2615"})
assert not reply["isError"], reply
titles = [t["title"] for t in json.loads(reply["content"][0]["text"])["tasks"]]
assert all(t + " \u2615" in titles for t in [title, *others]), titles
p.stdin.close()
assert p.wait(20) == 0
