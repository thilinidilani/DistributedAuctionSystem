package lk.jiat.ee.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class Auction implements Serializable {
    private static final long serialVersionUID = 1L;

    private Long auctionId;
    private String itemName;
    private String description;
    private BigDecimal startingPrice;
    private BigDecimal currentHighestBid;
    private String currentHighestBidder;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private AuctionStatus status;
    private String seller;
    private BigDecimal incrementAmount;

    // Store all bids for this auction
    private Map<String, BigDecimal> bidHistory;

    public enum AuctionStatus {
        PENDING, ACTIVE, CLOSED, CANCELLED
    }

    public Auction() {
        this.bidHistory = new ConcurrentHashMap<>();
        this.status = AuctionStatus.PENDING;
        this.incrementAmount = new BigDecimal("1.00");
    }

    public Auction(Long auctionId, String itemName, String description,
                   BigDecimal startingPrice, LocalDateTime startTime,
                   LocalDateTime endTime, String seller) {
        this();
        this.auctionId = auctionId;
        this.itemName = itemName;
        this.description = description;
        this.startingPrice = startingPrice;
        this.currentHighestBid = startingPrice;
        this.startTime = startTime;
        this.endTime = endTime;
        this.seller = seller;
    }

    // Getters and Setters
    public Long getAuctionId() { return auctionId; }
    public void setAuctionId(Long auctionId) { this.auctionId = auctionId; }

    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getStartingPrice() { return startingPrice; }
    public void setStartingPrice(BigDecimal startingPrice) { this.startingPrice = startingPrice; }

    public BigDecimal getCurrentHighestBid() { return currentHighestBid; }
    public void setCurrentHighestBid(BigDecimal currentHighestBid) {
        this.currentHighestBid = currentHighestBid;
    }

    public String getCurrentHighestBidder() { return currentHighestBidder; }
    public void setCurrentHighestBidder(String currentHighestBidder) {
        this.currentHighestBidder = currentHighestBidder;
    }

    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }

    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }

    public AuctionStatus getStatus() { return status; }
    public void setStatus(AuctionStatus status) { this.status = status; }

    public String getSeller() { return seller; }
    public void setSeller(String seller) { this.seller = seller; }

    public BigDecimal getIncrementAmount() { return incrementAmount; }
    public void setIncrementAmount(BigDecimal incrementAmount) {
        this.incrementAmount = incrementAmount;
    }

    public Map<String, BigDecimal> getBidHistory() { return bidHistory; }
    public void setBidHistory(Map<String, BigDecimal> bidHistory) {
        this.bidHistory = bidHistory;
    }

    /**
     * Check if auction is currently active
     */
    public boolean isActive() {
        LocalDateTime now = LocalDateTime.now();
        return status == AuctionStatus.ACTIVE &&
                now.isAfter(startTime) &&
                now.isBefore(endTime);
    }

    /**
     * Add a bid to the history
     */
    public void addBid(String bidder, BigDecimal amount) {
        bidHistory.put(bidder + "_" + System.currentTimeMillis(), amount);
    }

    @Override
    public String toString() {
        return "Auction{" +
                "auctionId=" + auctionId +
                ", itemName='" + itemName + '\'' +
                ", currentHighestBid=" + currentHighestBid +
                ", currentHighestBidder='" + currentHighestBidder + '\'' +
                ", status=" + status +
                '}';
    }
}
