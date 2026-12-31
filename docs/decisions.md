# Decisions and assumptions

Choices made while building, where the specification left room. Larger ones are in the [decision records](adr/).

## Settings and private folder

1. **All keys are below `jobhunt:`**, in camelCase. The prefix keeps them apart from Spring's own settings, and makes a mistyped key an error.
2. **Four values have no default** and are required: `applicationEmail`, the Google client id and secret, the run token and the database password. They are personal or secret, and the repository is public.
3. **The default file names are neutral** (`Job_Search_Tracker.xlsx`, `resume.pdf`). The real names are only in the private settings.
4. **Files of the earlier layout stay where they are** (`private/settings.yaml`, `private/chrome-profile` and others). Everything was copied. They can be deleted by hand once the app works.
5. **The browser profile was copied too**, so that existing sign-ins need not be repeated.
6. **LinkedIn is enabled in the example**, because its phases are part of the specification. LinkedIn forbids automation; one word in `portals.yaml` turns it off.
