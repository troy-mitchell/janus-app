# SPDX-License-Identifier: GPL-3.0-only
#
# What the end-to-end test needs of a watch, whichever it is.
import abc


class Failed(Exception):
    pass


def check(condition, what):
    if not condition:
        raise Failed(what)


class Watch(abc.ABC):
    address = name = None

    # The phone may know it already, from an earlier run
    known = False
    # Whether it can be told to restart
    restarts = False
    # What it has said, for whoever looks for a mistake
    log = ()

    @abc.abstractmethod
    def start(self):
        """Begin to advertise, not paired with anybody."""

    @abc.abstractmethod
    def stop(self):
        pass

    @abc.abstractmethod
    def do(self, command, **about):
        """answer, drop, hide, show, walk, ring, automatic, language, forget or lose_keys, and restart if it
        can: Watch.do_* in fakewatch.py."""

    @abc.abstractmethod
    def facts(self):
        """What it knows: battery, brightness, steps, offset, how many seconds its clock is behind, platform,
        automatic (whether it takes the phone's time) and automatic_language (whether it speaks the phone's
        language), both None if it has no such setting, language (en or zh), refused (how often it was asked to
        take one of the two while that is off, None if it does not say)."""

    @abc.abstractmethod
    def expect(self, event, seconds=15, **about):
        """Wait for the next such event, and return it."""

    @abc.abstractmethod
    def quiet(self):
        """Do not look at what it has said until now."""
