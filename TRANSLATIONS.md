# Translating Alya with Weblate

Alya uses Android resource XML for the app interface. Weblate should manage the two resource families as separate components so upstream strings and Alya-specific strings remain independently maintainable.

## Components

Import `weblate-components.json` into an existing Weblate project (for example, project slug `alya`) using Weblate's `import_json` management command, or create the components manually with the same settings.

| Component | Source file | Translation file mask | Format |
|---|---|---|---|
| Android strings | `app/src/main/res/values/strings.xml` | `app/src/main/res/values-*/strings.xml` | Android String Resource (`aresource`) |
| Alya strings | `app/src/main/res/values/alya_strings.xml` | `app/src/main/res/values-*/alya_strings.xml` | Android String Resource (`aresource`) |

Repository: `https://github.com/riy4nk/alya.git`

## Recommended Git workflow

1. Create a dedicated translation branch named `weblate` from the current `main` branch after this setup is merged.
2. Configure the main Weblate component to use the repository above and branch `weblate`.
3. Enable Weblate commits/pushes to that branch. Configure the GitHub credentials in Weblate itself; never store a personal access token in this repository.
4. Link the second component to the first component's VCS repository using Weblate's internal repository URL (`weblate://alya/android-strings`) so both components share the same checkout.
5. Review Weblate changes on `weblate`, then open a pull request from `weblate` to `main`. Do not let translations write directly to `main`.
6. Run Android resource validation and the app's normal CI build before merging translation updates.

## Important limitations and scope

- The `alya_strings.xml` source currently contains one `string-array` named `year_video_verbs`. Weblate's Android resource format documents that Android string arrays are not supported for translation. Keep this array maintained in source control and verify it is preserved when Weblate writes the component; do not assume the array is translated by Weblate.
- Plural resources are part of the Android resource component and must be checked for locale-appropriate quantity forms.
- Locale folder names in Android resources are not always identical to Weblate language codes (for example, legacy Android locale qualifiers and BCP-47 qualifiers). Review language mapping before enabling automatic creation of missing language files.
- `app/src/main/assets/changelog.json` is deliberately not included. It is structured release-note data, not Android string resources. The app currently bundles and reads this asset as one JSON document, so localized changelog support requires a separate schema/runtime change and JSON validation before it can safely be managed as another Weblate component.
- Weblate is not provisioned by committing these files. A project, repository credentials, components, and language permissions still need to be configured in the Weblate service.

## Source of truth

English files under `app/src/main/res/values/` are the source strings. Do not replace Alya wording with upstream Blazify/InnerTune wording without reviewing it in context. Preserve resource names and format placeholders such as `%1$s`, `%2$d`, and escaped XML characters.
