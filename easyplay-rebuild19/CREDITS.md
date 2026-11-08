# Credits and source scope

This module contains the project's own manual-operation orchestration, AIDL metadata inspection, state-machine tests, DEX overlay tooling and documentation. It builds incrementally from the exact previously published CarConnect 0.1.18 SD8227 package and retains that package's functionality and existing credits.

The schema reader and independent canonical audit reuse the project's own earlier BC03 and SD8227 tooling. The compiled dependency API is built from the separately included owned `easyplay-integration17` Java sources/stubs; it is never packaged as an APK overlay. Android API stubs, JUnit, D8, smali/JADX and signing tools must be obtained separately under their respective licenses.

No vendor APK/source, gocsdk binary, credentials, signing key or user log is included in the public patch source archive. Full application and dependency attribution remain subject to the base application's license and credit records.
