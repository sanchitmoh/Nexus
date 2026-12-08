import asyncio
import sys


def main() -> None:
    mode = sys.argv[1] if len(sys.argv) > 1 else "api"
    if mode == "api":
        import uvicorn

        uvicorn.run("app.main:app", host="0.0.0.0", port=8080)
        return
    if mode == "worker":
        from app.temporal.worker import run_worker

        asyncio.run(run_worker())
        return
    raise SystemExit(f"unknown ai-orchestrator mode: {mode}")


if __name__ == "__main__":
    main()
