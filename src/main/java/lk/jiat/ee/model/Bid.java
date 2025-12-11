package lk.jiat.ee.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Bid entity representing a bid placed by a user
 */
public class Bid implements Serializable {
    private static final long serialVersionUID = 1L;

    private Long bidId;
    private Long auctionId;
    private String bidderUsername;
    private BigDecimal bidAmount;
    private LocalDateTime bidTime;
    private BidStatus status;
    private String bidderSessionId;

    public enum BidStatus {
        SUBMITTED, ACCEPTED, REJECTED, OUTBID
    }

    public Bid() {
        this.bidTime = LocalDateTime.now();
        this.status = BidStatus.SUBMITTED;
    }

    public Bid(Long auctionId, String bidderUsername, BigDecimal bidAmount, String bidderSessionId) {
        this();
        this.auctionId = auctionId;
        this.bidderUsername = bidderUsername;
        this.bidAmount = bidAmount;
        this.bidderSessionId = bidderSessionId;
        this.bidId = System.currentTimeMillis(); // Simple ID generation
    }

    // Getters and Setters
    public Long getBidId() { return bidId; }
    public void setBidId(Long bidId) { this.bidId = bidId; }

    public Long getAuctionId() { return auctionId; }
    public void setAuctionId(Long auctionId) { this.auctionId = auctionId; }

    public String getBidderUsername() { return bidderUsername; }
    public void setBidderUsername(String bidderUsername) { this.bidderUsername = bidderUsername; }

    public BigDecimal getBidAmount() { return bidAmount; }
    public void setBidAmount(BigDecimal bidAmount) { this.bidAmount = bidAmount; }

    public LocalDateTime getBidTime() { return bidTime; }
    public void setBidTime(LocalDateTime bidTime) { this.bidTime = bidTime; }

    public BidStatus getStatus() { return status; }
    public void setStatus(BidStatus status) { this.status = status; }

    public String getBidderSessionId() { return bidderSessionId; }
    public void setBidderSessionId(String bidderSessionId) { this.bidderSessionId = bidderSessionId; }

    /**
     * Check if this bid is valid (amount is positive)
     */
    public boolean isValid() {
        return bidAmount != null && bidAmount.compareTo(BigDecimal.ZERO) > 0;
    }

    @Override
    public String toString() {
        return "Bid{" +
                "bidId=" + bidId +
                ", auctionId=" + auctionId +
                ", bidderUsername='" + bidderUsername + '\'' +
                ", bidAmount=" + bidAmount +
                ", bidTime=" + bidTime +
                ", status=" + status +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Bid)) return false;
        Bid bid = (Bid) o;
        return bidId != null && bidId.equals(bid.bidId);
    }

    @Override
    public int hashCode() {
        return bidId != null ? bidId.hashCode() : 0;
    }
}
