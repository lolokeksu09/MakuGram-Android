"""Repository routing for pinned personal-test Android builds."""
from apply_overlay import once


def prioritize_google(text, indent):
    old = indent + "mavenCentral()\n" + indent + "google()"
    new = (
        indent + "google()\n"
        + indent + "mavenCentral {\n"
        + indent + "    content { excludeGroupByRegex 'androidx([.].*)?' }\n"
        + indent + "}"
    )
    return once(text, old, new)
