package com.optionsbacktester.backtest;

import com.optionsbacktester.domain.MarketSnapshot;
import com.optionsbacktester.domain.ExpirationCutoff;
import com.optionsbacktester.domain.OptionContract;
import com.optionsbacktester.domain.OptionQuote;
import com.optionsbacktester.domain.OrderAction;
import com.optionsbacktester.domain.TradeLeg;
import com.optionsbacktester.domain.TradeProposal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

final class OpenSpread {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private final TradeProposal proposal;
    private final Instant openedAt;
    private final OptionContract shortContract;
    private final OptionContract longContract;
    private final int quantity;
    private final BigDecimal entryCredit;
    private final BigDecimal targetProfitUsd;
    private final BigDecimal entryCommission;
    private final BigDecimal entrySlippage;

    private OpenSpread(
            TradeProposal proposal,
            Instant openedAt,
            OptionContract shortContract,
            OptionContract longContract,
            int quantity,
            BigDecimal entryCredit,
            BigDecimal targetProfitUsd,
            BigDecimal entryCommission,
            BigDecimal entrySlippage
    ) {
        this.proposal = proposal;
        this.openedAt = openedAt;
        this.shortContract = shortContract;
        this.longContract = longContract;
        this.quantity = quantity;
        this.entryCredit = entryCredit;
        this.targetProfitUsd = targetProfitUsd;
        this.entryCommission = entryCommission;
        this.entrySlippage = entrySlippage;
    }

    static OpenSpread from(
            TradeProposal proposal,
            BigDecimal commissionPerContractPerLeg,
            BigDecimal slippagePerContractPerLeg
    ) {
        OptionContract shortContract = proposal.legs().stream()
                .filter(leg -> leg.action() == OrderAction.SELL)
                .map(TradeLeg::contract)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("proposal has no short leg"));
        OptionContract longContract = proposal.legs().stream()
                .filter(leg -> leg.action() == OrderAction.BUY)
                .map(TradeLeg::contract)
                .findFirst()
                .orElse(null);
        BigDecimal entryCommission = commissionPerContractPerLeg
                .multiply(BigDecimal.valueOf(
                        (longContract == null ? 1L : 2L) * proposal.quantity()
                ));
        BigDecimal entrySlippage = slippagePerContractPerLeg
                .multiply(BigDecimal.valueOf(
                        (longContract == null ? 1L : 2L) * proposal.quantity()
                ));
        return new OpenSpread(
                proposal,
                proposal.timestamp(),
                shortContract,
                longContract,
                proposal.quantity(),
                proposal.creditPerSpread(),
                proposal.targetProfitUsd(),
                entryCommission,
                entrySlippage
        );
    }

    TradeProposal proposal() {
        return proposal;
    }

    LocalDate expiration() {
        return shortContract.expiration();
    }

    boolean isExpiredAt(
            MarketSnapshot frame,
            ExpirationCutoff expirationCutoff
    ) {
        var marketTime = frame.timestamp().atZone(NEW_YORK);
        return marketTime.toLocalDate().isAfter(
                expirationCutoff.sessionDate())
                || (marketTime.toLocalDate().equals(
                        expirationCutoff.sessionDate())
                && !marketTime.toLocalTime().isBefore(
                        expirationCutoff.close()));
    }

    Optional<BigDecimal> executableCloseDebit(MarketSnapshot frame) {
        Optional<OptionQuote> shortQuote = quote(frame, shortContract);
        if (shortQuote.isEmpty()) {
            return Optional.empty();
        }
        if (shortQuote.orElseThrow().ask().signum() <= 0) {
            return Optional.empty();
        }
        if (longContract == null) {
            return Optional.of(shortQuote.orElseThrow().ask());
        }
        Optional<OptionQuote> longQuote = quote(frame, longContract);
        if (longQuote.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                shortQuote.orElseThrow().ask()
                        .subtract(longQuote.orElseThrow().bid())
                        .max(BigDecimal.ZERO)
        );
    }

    boolean hasReachedProfitTarget(BigDecimal closeDebit) {
        return grossPnl(closeDebit).compareTo(targetProfitUsd) >= 0;
    }

    BigDecimal markToMarketPnl(
            MarketSnapshot frame,
            ExpirationCutoff expirationCutoff
    ) {
        if (isExpiredAt(frame, expirationCutoff)) {
            return grossPnl(expirationSettlementDebit(frame))
                    .subtract(entryCommission)
                    .subtract(entrySlippage);
        }
        return executableCloseDebit(frame)
                .map(this::grossPnl)
                .orElse(BigDecimal.ZERO)
                .subtract(entryCommission)
                .subtract(entrySlippage);
    }

    BacktestTrade closeWithQuotes(
            MarketSnapshot frame,
            BigDecimal closeDebit,
            BigDecimal commissionPerContractPerLeg,
            BigDecimal slippagePerContractPerLeg,
            BacktestExitReason reason
    ) {
        return closeWithQuotes(frame, closeDebit,
                commissionPerContractPerLeg, slippagePerContractPerLeg,
                reason, false);
    }

    BacktestTrade closeWithQuotes(
            MarketSnapshot frame,
            BigDecimal closeDebit,
            BigDecimal commissionPerContractPerLeg,
            BigDecimal slippagePerContractPerLeg,
            BacktestExitReason reason,
            boolean waiveExitCommission
    ) {
        BigDecimal exitCommission = waiveExitCommission
                ? BigDecimal.ZERO
                : commissionPerContractPerLeg
                        .multiply(BigDecimal.valueOf(
                                (longContract == null ? 1L : 2L) * quantity
                        ));
        BigDecimal commissions = entryCommission.add(exitCommission);
        BigDecimal exitSlippage = slippagePerContractPerLeg
                .multiply(BigDecimal.valueOf(
                        (longContract == null ? 1L : 2L) * quantity
                ));
        BigDecimal slippage = entrySlippage.add(exitSlippage);
        BigDecimal grossPnl = grossPnl(closeDebit);
        return trade(frame.timestamp(), closeDebit, grossPnl, commissions,
                slippage, reason);
    }

    BacktestTrade settleAtExpiration(MarketSnapshot frame) {
        BigDecimal settlementDebit = expirationSettlementDebit(frame);
        BigDecimal grossPnl = grossPnl(settlementDebit);
        return trade(
                frame.timestamp(),
                settlementDebit,
                grossPnl,
                entryCommission,
                entrySlippage,
                BacktestExitReason.EXPIRATION
        );
    }

    BacktestTrade settleAtEstimatedExpiration(
            Instant settlementTime,
            BigDecimal estimatedUnderlyingPrice
    ) {
        BigDecimal shortIntrinsic = intrinsicValue(
                shortContract, estimatedUnderlyingPrice);
        BigDecimal longIntrinsic = longContract == null
                ? BigDecimal.ZERO
                : intrinsicValue(longContract, estimatedUnderlyingPrice);
        BigDecimal settlementDebit = shortIntrinsic
                .subtract(longIntrinsic)
                .max(BigDecimal.ZERO);
        BigDecimal grossPnl = grossPnl(settlementDebit);
        return trade(
                settlementTime,
                settlementDebit,
                grossPnl,
                entryCommission,
                entrySlippage,
                BacktestExitReason.ESTIMATED_EXPIRATION
        );
    }

    private BacktestTrade trade(
            Instant closedAt,
            BigDecimal exitDebit,
            BigDecimal grossPnl,
            BigDecimal commissions,
            BigDecimal slippage,
            BacktestExitReason reason
    ) {
        return new BacktestTrade(
                proposal.strategyId(),
                openedAt,
                closedAt,
                shortContract,
                longContract,
                quantity,
                entryCredit,
                exitDebit.setScale(4, RoundingMode.HALF_UP),
                grossPnl,
                commissions,
                slippage,
                grossPnl.subtract(commissions).subtract(slippage),
                reason
        );
    }

    private BigDecimal expirationSettlementDebit(MarketSnapshot frame) {
        BigDecimal shortIntrinsic = intrinsicValue(
                shortContract, frame.underlyingPrice());
        BigDecimal longIntrinsic = longContract == null
                ? BigDecimal.ZERO
                : intrinsicValue(longContract, frame.underlyingPrice());
        return shortIntrinsic.subtract(longIntrinsic).max(BigDecimal.ZERO);
    }

    private BigDecimal intrinsicValue(
            OptionContract contract,
            BigDecimal underlyingPrice
    ) {
        return switch (contract.type()) {
            case PUT -> contract.strike().subtract(underlyingPrice)
                    .max(BigDecimal.ZERO);
            case CALL -> underlyingPrice.subtract(contract.strike())
                    .max(BigDecimal.ZERO);
        };
    }

    private BigDecimal grossPnl(BigDecimal closeDebit) {
        return entryCredit.subtract(closeDebit)
                .multiply(BigDecimal.valueOf(shortContract.multiplier()))
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private Optional<OptionQuote> quote(MarketSnapshot frame, OptionContract contract) {
        return frame.optionChain().stream()
                .filter(candidate -> candidate.contract().equals(contract))
                .findFirst();
    }
}
