"""Ubuntu Agent entrypoint. Can also run on Windows for local testing."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from api.server import create_app  # noqa: E402
from config.settings import settings  # noqa: E402
from task.manager import TaskManager  # noqa: E402

app = create_app()


def run_once(instruction: str, task_id: str | None = None) -> None:
    manager = TaskManager()
    task = manager.create(instruction, task_id)
    result = manager.run(task.taskId)
    print(json.dumps(result.model_dump(), ensure_ascii=False, indent=2))
    if result.status.value != "SUCCESS":
        sys.exit(1)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Ubuntu desktop agent")
    parser.add_argument("instruction", nargs="?", help="natural language instruction")
    parser.add_argument("--task-id", dest="task_id")
    parser.add_argument("--serve", action="store_true", help="start HTTP API")
    args = parser.parse_args()
    if args.serve:
        import uvicorn

        uvicorn.run(app, host=settings.agent_host, port=settings.agent_port)
    elif args.instruction:
        run_once(args.instruction, args.task_id)
    else:
        parser.print_help()
        sys.exit(2)
