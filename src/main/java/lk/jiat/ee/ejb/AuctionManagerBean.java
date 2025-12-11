package lk.jiat.ee.ejb;

import lk.jiat.ee.model.Auction;
import lk.jiat.ee.model.Auction.AuctionStatus;

import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@Singleton
@Startup
public class AuctionManagerBean {

    private static final Logger logger = Logger.getLogger(AuctionManagerBean.class.getName());

    // Thread-safe storage for auctions
    private final Map<Long, Auction> activeAuctions = new ConcurrentHashMap<>();
    private final AtomicLong auctionIdGenerator = new AtomicLong(1);

    // System configuration
    private BigDecimal defaultIncrementAmount = new BigDecimal("1.00");
    private int maxConcurrentBids = 1000;
    private long auctionTimeoutMinutes = 60;

    // Statistics
    private final AtomicLong totalBidsProcessed = new AtomicLong(0);
    private final AtomicLong totalAuctionsCreated = new AtomicLong(0);

    @PostConstruct
    public void initialize() {
        logger.info("AuctionManagerSingleton initialized");
        createSampleAuctions();
    }

    @PreDestroy
    public void cleanup() {
        logger.info("AuctionManagerSingleton shutting down");
        logger.info("Total auctions created: " + totalAuctionsCreated.get());
        logger.info("Total bids processed: " + totalBidsProcessed.get());
    }

    /**
     * Create a new auction
     */
    @Lock(LockType.WRITE)
    public Long createAuction(String itemName, String description, BigDecimal startingPrice,
                              LocalDateTime startTime, LocalDateTime endTime, String seller) {
        Long auctionId = auctionIdGenerator.getAndIncrement();

        Auction auction = new Auction(auctionId, itemName, description, startingPrice,
                startTime, endTime, seller);
        auction.setStatus(AuctionStatus.ACTIVE);

        activeAuctions.put(auctionId, auction);
        totalAuctionsCreated.incrementAndGet();

        logger.info("Created auction: " + auction);
        return auctionId;
    }

    /**
     * Get auction by ID
     */
    @Lock(LockType.READ)
    public Auction getAuction(Long auctionId) {
        return activeAuctions.get(auctionId);
    }

    /**
     * Get all active auctions
     */
    @Lock(LockType.READ)
    public List<Auction> getAllActiveAuctions() {
        return activeAuctions.values().stream()
                .filter(auction -> auction.getStatus() == AuctionStatus.ACTIVE)
                .sorted(Comparator.comparing(Auction::getStartTime))
                .collect(Collectors.toList());
    }

    /**
     * Update auction status
     */
    @Lock(LockType.WRITE)
    public boolean updateAuctionStatus(Long auctionId, AuctionStatus newStatus) {
        Auction auction = activeAuctions.get(auctionId);
        if (auction != null) {
            auction.setStatus(newStatus);
            logger.info("Updated auction " + auctionId + " status to " + newStatus);
            return true;
        }
        return false;
    }

    /**
     * Check and close expired auctions
     */
    @Lock(LockType.WRITE)
    public List<Auction> checkAndCloseExpiredAuctions() {
        List<Auction> expiredAuctions = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (Auction auction : activeAuctions.values()) {
            if (auction.getStatus() == AuctionStatus.ACTIVE &&
                    now.isAfter(auction.getEndTime())) {
                auction.setStatus(AuctionStatus.CLOSED);
                expiredAuctions.add(auction);
                logger.info("Closed expired auction: " + auction.getAuctionId());
            }
        }

        return expiredAuctions;
    }

    /**
     * Get system statistics
     */
    @Lock(LockType.READ)
    public Map<String, Object> getSystemStatistics() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalAuctions", activeAuctions.size());
        stats.put("activeAuctions",
                activeAuctions.values().stream()
                        .filter(a -> a.getStatus() == AuctionStatus.ACTIVE)
                        .count());
        stats.put("totalBidsProcessed", totalBidsProcessed.get());
        stats.put("totalAuctionsCreated", totalAuctionsCreated.get());
        stats.put("maxConcurrentBids", maxConcurrentBids);
        return stats;
    }

    /**
     * Increment bid counter for statistics
     */
    @Lock(LockType.WRITE)
    public void incrementBidCounter() {
        totalBidsProcessed.incrementAndGet();
    }

    /**
     * Get configuration values
     */
    @Lock(LockType.READ)
    public BigDecimal getDefaultIncrementAmount() {
        return defaultIncrementAmount;
    }

    @Lock(LockType.READ)
    public int getMaxConcurrentBids() {
        return maxConcurrentBids;
    }

    @Lock(LockType.READ)
    public long getAuctionTimeoutMinutes() {
        return auctionTimeoutMinutes;
    }

    /**
     * Update configuration
     */
    @Lock(LockType.WRITE)
    public void updateConfiguration(BigDecimal incrementAmount, int maxBids, long timeoutMinutes) {
        this.defaultIncrementAmount = incrementAmount;
        this.maxConcurrentBids = maxBids;
        this.auctionTimeoutMinutes = timeoutMinutes;
        logger.info("Configuration updated");
    }

    /**
     * Create sample auctions for testing
     */
    private void createSampleAuctions() {
        try {
            LocalDateTime now = LocalDateTime.now();

            createAuction("Vintage Watch", "Rare vintage watch from 1950s",
                    new BigDecimal("100.00"), now, now.plusHours(2), "seller1");

            createAuction("Antique Vase", "Beautiful antique vase",
                    new BigDecimal("50.00"), now, now.plusHours(1), "seller2");

            createAuction("Collectible Coin", "Rare gold coin",
                    new BigDecimal("200.00"), now, now.plusHours(3), "seller3");

            logger.info("Sample auctions created successfully");
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error creating sample auctions", e);
        }
    }


}
