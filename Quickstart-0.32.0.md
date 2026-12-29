# Varians for Oxygen 0.32.0 · Quick start

This experimental plugin was written with generative AI assistance. It targets Oxygen XML Editor 29 desktop. The main controls are available in seven languages. Choose Varians → Language and restart Oxygen. The main diagnostic messages and dialogs use the selected language. Technical logs and some low-level errors remain in French. This release includes the Apache-2.0 license and synthetic examples.

1. Extract the installation ZIP into a local folder. Keep the files together. Open Installer.html in a browser and copy the local catalog URL. In Oxygen's add-on manager, select that catalog and the Varians entry. Oxygen will see an unsigned package. Compare SHA-256 checksums against a trusted copy first. Restart Oxygen. Avoid duplicate installations.
2. Open the master TEI file of a working copy. Under **Varians**, select **Link a Varians project…** and choose the matching project.xml. For a standalone document with facsimile references choose **Follow active TEI**.
3. Put the caret after a line beginning. **Lines** fits all selected lines on the current image. **Page** shows the entire view. If a click overlaps several destinations, choose the intended passage in the list.
4. **Detach** moves the live panel into a plugin window. **Reattach** returns it to its original Oxygen view. Dragging the Oxygen tab directly uses the host docking system. Save your arrangement with **Save layout** before running the exercise.

## Verify the installation

Save edits and reattach panels. Under **Varians → Run automated checks…**, use **Local test** to exercise the bundled demonstration without pointer control. Keep the application visible. The optional **Full test with HTTPS and export…** also requests network access, exports a report to the chosen local folder and can guide the tab gesture. Allow pointer automation only if you intend to run it. Escape cancels the gesture phase.

Open Resultats.html and select the final Retour JSON. An Etape file is an intermediate checkpoint. A single screen can pass every local check while retaining a partial multi-monitor result. To cover monitor changes, use an extended desktop with two or more displays and keep its configuration stable during the run.

For a quick diagnostic, distinguish a missing link, a declared lacuna and a missing rectangle. Try the bundled demonstration before testing a remote image. Project settings and alignment files belong to the edition. Display preferences belong to the local workstation.

## If a project save was interrupted

Stop editing on all computers, let the sync client settle, and copy the entire project folder including hidden files to a separate location. Run **Check a project** on the copy. A lock may belong to a live writer. Do not remove it or resume saving until the owner and the current version are known. Compare the verified backup with the current project. Review any cloud revisions. Test the chosen version in a separate folder before accepting it. No rollback is performed automatically.

The security log in **Varians → Journal de sécurité de la session** retains only the last 100 event codes with timestamps in memory. Other diagnostic reports may contain local paths. Inspect a report before sharing. **Actualiser les ressources** clears refusals for a new consent prompt. **Arrêter le suivi** clears grants, previous refusals and event history.
