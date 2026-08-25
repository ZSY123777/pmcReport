from __future__ import annotations

from models.actions import StepProgressItem, TaskPlan, TaskProgress, TaskRecord


def init_progress(task: TaskRecord, plan: TaskPlan) -> None:
    steps = [
        StepProgressItem(
            index=index,
            action=step.action,
            description=(step.description or step.action).strip(),
        )
        for index, step in enumerate(plan.steps, start=1)
    ]
    task.progress = TaskProgress(current=0, total=len(steps), currentDescription="", steps=steps)


def mark_step(task: TaskRecord, index: int, status: str, *, logs: list[str] | None = None) -> None:
    if not task.progress or index < 1 or index > len(task.progress.steps):
        return
    item = task.progress.steps[index - 1]
    item.status = status  # type: ignore[assignment]
    if logs:
        for line in logs:
            text = str(line).strip()
            if text and text not in item.logs:
                item.logs.append(text)
    task.progress.current = index
    task.progress.currentDescription = item.description
