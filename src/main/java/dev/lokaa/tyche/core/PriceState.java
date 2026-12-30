package dev.lokaa.tyche.core;

import dev.lokaa.tyche.core.PriceBook.Basis;

/**
 * What is known about one item's price right now, and in one line what is wrong with it. The price fetcher hands these out.
 *
 * @param kind    how its last lookup went
 * @param basis   where the price it counts at comes from, {@link Basis#NONE} for no price at all
 * @param price   coins for one before tax, 0 without a price
 * @param at      when that price was true, 0 without one and for one you set yourself
 * @param checked false for an offer or listing that should be held against the week's prices but couldn't be, because
 *                they failed to load or too few sold
 * @param sold    the median of what it sold for in the last days, 0 for unknown or for one that isn't priced by its cheapest listing
 */
public record PriceState(Kind kind, Basis basis, double price, long at, boolean checked, double sold) {

    public enum Kind {
        /**
         * The first answer about it is on its way, or the week's prices it has to be held against. A chest that holds it
         * gets no verdict before that. Also when nothing has asked for it yet.
         */
        WAITING,
        PRICED,
        /** Nobody sells it now. It may still have a price, from this week's sales or from when it was last listed. */
        NOT_LISTED,
        /** The last lookup failed. It may still have an older price. */
        FAILED
    }

    /** Prices older than this aren't good enough for a firm verdict. */
    public static final long OUTDATED_MS = 30 * 60_000L;

    /** A lowest BIN this many times above or below what the item sells for gets a warning. It counts all the same. */
    static final double FAR_OFF = 1.5;

    /** Without one, the item counts as 0. For a {@link CostlyDrops costly} drop that says nothing about its chest. */
    public boolean hasPrice() {
        return basis != Basis.NONE;
    }

    public boolean outdated(long now) {
        return hasPrice() && basis != Basis.YOURS && now - at > OUTDATED_MS;
    }

    /** The panel's line about this item, or null when its price is as good as it gets. */
    public String note(String name, long now) {
        if (kind == Kind.WAITING) return "Waiting for the price of " + name + "...";
        if (!hasPrice()) return "No price for " + name + (kind == Kind.FAILED ? ": it failed to load" : ": nobody sells it");
        if (basis == Basis.OLD_LISTING && outdated(now)) return "Nobody sells " + name + " now, using its price from " + PriceBook.age(at);
        if (basis == Basis.FEW_SALES) return "Few sales of " + name + " and none listed, so its price is a guess";
        if (kind == Kind.FAILED && outdated(now)) return "The price of " + name + " failed to load, using the one from " + PriceBook.age(at);
        if (sold > 0 && (price > sold * FAR_OFF || price * FAR_OFF < sold)) {
            return "Odd price: " + name + "'s lowest BIN is " + KismetCalculator.fmtCoins(price, false) + ", but it sells for " + KismetCalculator.fmtCoins(sold, false);
        }
        return checked ? null : "The price of " + name + " couldn't be checked against this week's";
    }
}
