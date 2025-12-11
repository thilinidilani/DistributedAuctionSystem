package lk.jiat.ee.ejb;

import lk.jiat.ee.model.Auction;
import lk.jiat.ee.model.Bid;

import jakarta.ejb.EJB;
import jakarta.ejb.Stateful;
import jakarta.ejb.Remove;
import jakarta.ejb.PostActivate;
import jakarta.ejb.PrePassivate;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.logging.Logger;

@Stateful
public class UserSessionBean implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Logger logger = Logger.getLogger(UserSessionBean.class.getName());

    @EJB
    private AuctionManagerBean auctionManager;

    @EJB
    private BidManagerBean bidManager;

    // User session data
    private String username;
    private String sessionId;
    private LocalDateTime loginTime;
    private LocalDateTime lastActivity;
    private boolean isActive;

    // User's auction activities
    private Set<Long> watchedAuctions;
    private List<Bid> userBids;
    private Map<Long, BigDecimal> maxBidLimits;

    // Session statistics
    private int totalBidsPlaced;
    private int totalAuctionsWon;
    private BigDecimal totalAmountBid;

    @PostConstruct
    public void initialize() {
        this.sessionId = generateSessionId();
        this.loginTime = LocalDateTime.now();
        this.lastActivity = LocalDateTime.now();
        this.isActive = true;
        this.watchedAuctions = new HashSet<>();
        this.userBids = new ArrayList<>();
        this.maxBidLimits = new HashMap<>();
        this.totalBidsPlaced = 0;
        this.totalAuctionsWon = 0;
        this.totalAmountBid = BigDecimal.ZERO;

        logger.info("UserSessionBean initialized for session: " + sessionId);
    }

    @PreDestroy
    public void cleanup() {
        logger.info("UserSessionBean destroyed for user: " + username +
                ", session: " + sessionId);
    }

    @PostActivate
    public void activated() {
        logger.info("UserSessionBean activated for user: " + username);
    }

    @PrePassivate
    public void passivated() {
        logger.info("UserSessionBean passivated for user: " + username);
    }

    /**
     * Login user and start session
     */
    public boolean login(String username) {
        if (username == null || username.trim().isEmpty()) {
            return false;
        }

        this.username = username.trim();
        this.loginTime = LocalDateTime.now();
        this.lastActivity = LocalDateTime.now();
        this.isActive = true;

        logger.info("User logged in: " + username + ", session: " + sessionId);
        return true;
    }

    /**
     * Place a bid on an auction
     */
    public Bid.BidStatus placeBid(Long auctionId, BigDecimal bidAmount) {
        if (!isActive || username == null) {
            return Bid.BidStatus.REJECTED;
        }

        updateLastActivity();

        // Check if bid exceeds user's maximum limit for this auction
        BigDecimal maxLimit = maxBidLimits.get(auctionId);
        if (maxLimit != null && bidAmount.compareTo(maxLimit) > 0) {
            logger.warning("Bid exceeds user's maximum limit: " + bidAmount + " > " + maxLimit);
            return Bid.BidStatus.REJECTED;
        }

        // Submit bid through bid manager
        Bid.BidStatus status = bidManager.submitBid(auctionId, username, bidAmount, sessionId);

        if (status == Bid.BidStatus.ACCEPTED) {
            // Update session statistics
            totalBidsPlaced++;
            totalAmountBid = totalAmountBid.add(bidAmount);

            // Add to watched auctions
            watchedAuctions.add(auctionId);

            // Store bid in user's history
            Bid userBid = new Bid(auctionId, username, bidAmount, sessionId);
            userBid.setStatus(status);
            userBids.add(userBid);

            logger.info("Bid placed successfully by " + username + ": " + bidAmount);
        }

        return status;
    }

    /**
     * Set maximum bid limit for an auction
     */
    public void setMaxBidLimit(Long auctionId, BigDecimal maxAmount) {
        if (maxAmount != null && maxAmount.compareTo(BigDecimal.ZERO) > 0) {
            maxBidLimits.put(auctionId, maxAmount);
            logger.info("Max bid limit set for auction " + auctionId + ": " + maxAmount);
        }
    }

    /**
     * Add auction to watch list
     */
    public void watchAuction(Long auctionId) {
        if (auctionManager.getAuction(auctionId) != null) {
            watchedAuctions.add(auctionId);
            updateLastActivity();
            logger.info("User " + username + " watching auction: " + auctionId);
        }
    }

    /**
     * Remove auction from watch list
     */
    public void unwatchAuction(Long auctionId) {
        watchedAuctions.remove(auctionId);
        updateLastActivity();
        logger.info("User " + username + " stopped watching auction: " + auctionId);
    }

    /**
     * Get user's watched auctions
     */
    public List<Auction> getWatchedAuctions() {
        updateLastActivity();
        List<Auction> auctions = new ArrayList<>();

        for (Long auctionId : watchedAuctions) {
            Auction auction = auctionManager.getAuction(auctionId);
            if (auction != null) {
                auctions.add(auction);
            }
        }

        return auctions;
    }

    /**
     * Get user's bid history
     */
    public List<Bid> getUserBidHistory() {
        updateLastActivity();
        return new ArrayList<>(userBids);
    }

    /**
     * Get user's current winning auctions
     */
    public List<Auction> getCurrentWinningAuctions() {
        updateLastActivity();
        List<Auction> winningAuctions = new ArrayList<>();

        for (Long auctionId : watchedAuctions) {
            Auction auction = auctionManager.getAuction(auctionId);
            if (auction != null && username.equals(auction.getCurrentHighestBidder())) {
                winningAuctions.add(auction);
            }
        }

        return winningAuctions;
    }

    /**
     * Auto-increment bid for an auction
     */
    public Bid.BidStatus autoIncrementBid(Long auctionId) {
        if (!isActive || username == null) {
            return Bid.BidStatus.REJECTED;
        }

        updateLastActivity();
        return bidManager.autoIncrementBid(auctionId, username, sessionId);
    }

    /**
     * Get session statistics
     */
    public Map<String, Object> getSessionStatistics() {
        updateLastActivity();
        Map<String, Object> stats = new HashMap<>();
        stats.put("username", username);
        stats.put("sessionId", sessionId);
        stats.put("loginTime", loginTime);
        stats.put("lastActivity", lastActivity);
        stats.put("totalBidsPlaced", totalBidsPlaced);
        stats.put("totalAuctionsWon", totalAuctionsWon);
        stats.put("totalAmountBid", totalAmountBid);
        stats.put("watchedAuctionsCount", watchedAuctions.size());
        stats.put("sessionDurationMinutes",
                java.time.Duration.between(loginTime, LocalDateTime.now()).toMinutes());

        return stats;
    }

    /**
     * Check if session is still active
     */
    public boolean isSessionActive() {
        // Consider session inactive if no activity for 30 minutes
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(30);
        return isActive && lastActivity.isAfter(threshold);
    }

    /**
     * Logout and clean up session
     */
    @Remove
    public void logout() {
        isActive = false;
        logger.info("User logged out: " + username + ", session: " + sessionId);
    }

    /**
     * Update last activity timestamp
     */
    private void updateLastActivity() {
        this.lastActivity = LocalDateTime.now();
    }

    /**
     * Generate unique session ID
     */
    private String generateSessionId() {
        return "SESSION_" + System.currentTimeMillis() + "_" +
                UUID.randomUUID().toString().substring(0, 8);
    }

    // Getters
    public String getUsername() { return username; }
    public String getSessionId() { return sessionId; }
    public LocalDateTime getLoginTime() { return loginTime; }
    public LocalDateTime getLastActivity() { return lastActivity; }
    public boolean isActive() { return isActive; }
    public Set<Long> getWatchedAuctionIds() { return new HashSet<>(watchedAuctions); }
    public int getTotalBidsPlaced() { return totalBidsPlaced; }
    public BigDecimal getTotalAmountBid() { return totalAmountBid; }
}
