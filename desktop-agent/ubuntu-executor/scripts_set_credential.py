from __future__ import annotations

import argparse
import getpass

import keyring

SERVICE = "desktop-agent"


def main() -> None:
    parser = argparse.ArgumentParser(description="Save a credential into Windows Credential Manager")
    parser.add_argument("credential_id", help="e.g. SAP_PROD")
    args = parser.parse_args()
    secret = getpass.getpass(f"Password for {args.credential_id}: ")
    keyring.set_password(SERVICE, args.credential_id, secret)
    print(f"saved credential_id={args.credential_id}")


if __name__ == "__main__":
    main()
