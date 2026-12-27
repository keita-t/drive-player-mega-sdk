#!/usr/bin/env python3
"""Lists the native functions of the MEGA SDK's Java bindings that one class can come to call.

  exported-functions.py <class directory> <entry class>

Prints one symbol per line: what libmega.so has to export for <entry class>, and all it has to. The bindings declare a
native function for every call of the SDK, over two thousand, and a library that exports them all keeps the whole SDK.
The virtual machine looks a native function up when it is first called, so one that is missing here fails at run time
alone. The list is therefore read from the compiled classes, by following every call from the entry class, and nothing of
it is written by hand.

What is followed goes beyond what can happen rather than short of it: a call of a method reaches every override of it, and a
class that is touched reaches its static initializer and its finalizer. What native code calls is known from how SWIG
writes a director, a Java class whose methods the library calls: such a class makes itself known with
<class>_director_connect, and is called by the static methods SwigDirector_<class>_... of the class of native functions.
"""
import pathlib
import re
import subprocess
import sys

HEADER = re.compile(r"^(?:[\w ]+ )?(?:class|interface|enum) ([\w.$]+)")
SUPERTYPE = re.compile(r"\b(?:extends|implements) ([\w.$, ]+)")
MEMBER = re.compile(r"^  (?!  )(.*?)([\w.$<>]+)\(.*\).*;$|^  static \{\};$")
DESCRIPTOR = re.compile(r"^    descriptor: (\S+)$")
CALL = re.compile(r"// (?:Interface)?Method (?:([\w/$]+)\.)?\"?([\w$<>]+)\"?:(\(\S*)$")
TOUCH = re.compile(r"// (?:class |Field )([\w/$]+)(?:\.[\w$]+:\S+)?$")
CONNECT = re.compile(r"^(\w+)_director_connect$")


class Bindings:
    """The compiled classes: their supertypes, and for each method what it calls and which classes it touches."""

    def __init__(self, directory):
        self.supertypes = {}
        self.methods = {}
        self.native = set()
        files = sorted(str(file) for file in pathlib.Path(directory).rglob("*.class"))
        if not files:
            sys.exit(f"{directory} holds no compiled class")
        listing = subprocess.run(["javap", "-p", "-s", "-c", *files], check=True, capture_output=True, text=True).stdout
        owner = method = pending = None
        for line in listing.splitlines():
            if header := HEADER.match(line):
                owner = header[1].replace(".", "/")
                named = [name.strip() for group in SUPERTYPE.findall(line) for name in group.split(",")]
                self.supertypes[owner] = [name.replace(".", "/") for name in named]
                method = None
            elif member := MEMBER.match(line):
                name = member[2] or "<clinit>"
                pending = ("<init>" if name.replace(".", "/") == owner else name, " native " in f" {member[1] or ''}")
            elif pending and (descriptor := DESCRIPTOR.match(line)):
                method = (owner, pending[0], descriptor[1])
                self.methods[method] = (set(), set())
                if pending[1]:
                    self.native.add(method)
                pending = None
            elif method and (call := CALL.search(line)):
                self.methods[method][0].add((call[1] or owner, call[2], call[3]))
            elif method and (touch := TOUCH.search(line)):
                self.methods[method][1].add(touch[1])

    def ancestors(self, name):
        """[name] and what it inherits from, the nearest first."""
        found = [name]
        for known in found:
            found.extend(supertype for supertype in self.supertypes.get(known, []) if supertype not in found)
        return found

    def targets(self, call):
        """The methods a call may come to: the one its class has or inherits, and what overrides it."""
        owner, name, descriptor = call
        inherited = next((m for a in self.ancestors(owner) if (m := (a, name, descriptor)) in self.methods), None)
        if inherited:
            yield inherited
        if name.startswith("<"):
            return
        for other in self.supertypes:
            if (other, name, descriptor) in self.methods and owner in self.ancestors(other):
                yield (other, name, descriptor)

    def reachable(self, entry):
        """Every method that may run once [entry] is used in any way."""
        classes, methods = set(), set()
        # A class nested in the entry class, and what the compiler makes of a lambda, are the entry class's own.
        waiting = [m for m in self.methods if m[0] == entry or m[0].startswith(entry + "$")]
        if not waiting:
            sys.exit(f"{entry} is not among the compiled classes")
        while waiting:
            method = waiting.pop()
            if method in methods:
                continue
            methods.add(method)
            calls, touched = self.methods[method]
            for call in calls:
                waiting.extend(self.targets(call))
            for name in {method[0], *touched, *(call[0] for call in calls)} - classes:
                classes.add(name)
                waiting.extend(m for m in self.methods if m[0] == name and m[1] in ("<clinit>", "finalize"))
            if method in self.native and (director := CONNECT.match(method[1])):
                called = f"SwigDirector_{director[1]}_"
                waiting.extend(m for m in self.methods if m[0] == method[0] and m[1].startswith(called))
        return methods


def symbol(method):
    """The name the virtual machine looks the native [method] up by."""
    def mangled(name):
        return "".join(
            c if c.isascii() and c.isalnum() else {"/": "_", "_": "_1"}.get(c) or f"_0{ord(c):04x}" for c in name)
    return f"Java_{mangled(method[0])}_{mangled(method[1])}"


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    bindings = Bindings(sys.argv[1])
    reached = bindings.reachable(sys.argv[2].replace(".", "/")) & bindings.native
    if not reached:
        sys.exit(f"{sys.argv[2]} calls no native function")
    print("\n".join(sorted(symbol(method) for method in reached)))


if __name__ == "__main__":
    main()
