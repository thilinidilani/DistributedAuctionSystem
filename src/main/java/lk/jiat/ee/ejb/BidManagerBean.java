package lk.jiat.ee.ejb;

import lk.jiat.ee.model.Auction;
import lk.jiat.ee.model.Bid;
import lk.jiat.ee.model.Bid.BidStatus;

import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Queue;
import jakarta.jms.TextMessage;
import jakarta.annotation.Resource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;

@Stateless
@TransactionAttribute(TransactionAttributeType.REQUIRED)
public class BidManagerBean {

    private static final Logger logger = Logger.getLogger(BidManagerBean.class.getName());

    @EJB
    private AuctionManagerBean auctionManager;

    @Inject
    private JMSContext jmsContext;

    @Resource(lookup = "java:/jms/queue/BidQueue")
    private Queue bidQueue;

    // Thread-safe storage for bids
    private static final Map<Long, List<Bid>> auctionBids = new ConcurrentHashMap<>();
    private static final ReentrantReadWriteLock bidLock = new ReentrantReadWriteLock();


    public BidStatus submitBid(Long auctionId, String bidderUsername,
                               BigDecimal bidAmount, String sessionId) {

        logger.info("Processing bid: " + bidAmount + " from " + bidderUsername +
                " for auction " + auctionId);

        try {
            // Validate bid
            BidStatus validationResult = validateBid(auctionId, bidderUsername, bidAmount);
            if (validationResult != BidStatus.ACCEPTED) {
                return validationResult;
            }

            // Create bid object
            Bid bid = new Bid(auctionId, bidderUsername, bidAmount, sessionId);

            // Process bid with concurrency control
            bidLock.writeLock().lock();
            try {
                Auction auction = auctionManager.getAuction(auctionId);
                if (auction == null || !auction.isActive()) {
                    bid.setStatus(BidStatus.REJECTED);
                    return BidStatus.REJECTED;
                }

                // Check if bid is higher than current highest
                if (bidAmount.compareTo(auction.getCurrentHighestBid()) > 0) {
                    // Update auction with new highest bid
                    auction.setCurrentHighestBid(bidAmount);
                    auction.setCurrentHighestBidder(bidderUsername);
                    auction.addBid(bidderUsername, bidAmount);

                    bid.setStatus(BidStatus.ACCEPTED);

                    // Store bid
                    auctionBids.computeIfAbsent(auctionId, k -> new ArrayList<>()).add(bid);

                    // Send notification via JMS
                    sendBidNotification(bid, auction);

                    // Update statistics
                    auctionManager.incrementBidCounter();

                    logger.info("Bid accepted: " + bid);
                    return BidStatus.ACCEPTED;
                } else {
                    bid.setStatus(BidStatus.REJECTED);
                    logger.info("Bid rejected - amount too low: " + bid);
                    return BidStatus.REJECTED;
                }

            } finally {
                bidLock.writeLock().unlock();
            }

        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error processing bid", e);
            return BidStatus.REJECTED;
        }
    }

    /**
     * Validate bid before processing
     */
    private BidStatus validateBid(Long auctionId, String bidderUsername, BigDecimal bidAmount) {
        // Check if auction exists
        Auction auction = auctionManager.getAuction(auctionId);
        if (auction == null) {
            logger.warning("Bid validation failed: Auction not found - " + auctionId);
            return BidStatus.REJECTED;
        }

        // Check if auction is active
        if (!auction.isActive()) {
            logger.warning("Bid validation failed: Auction not active - " + auctionId);
            return BidStatus.REJECTED;
        }

        // Check if bidder is not the seller
        if (auction.getSeller().equals(bidderUsername)) {
            logger.warning("Bid validation failed: Seller cannot bid on own auction");
            return BidStatus.REJECTED;
        }

        // Check if bid amount is valid
        if (bidAmount == null || bidAmount.compareTo(BigDecimal.ZERO) <= 0) {
            logger.warning("Bid validation failed: Invalid bid amount");
            return BidStatus.REJECTED;
        }

        // Check minimum increment
        BigDecimal minimumBid = auction.getCurrentHighestBid()
                .add(auctionManager.getDefaultIncrementAmount());
        if (bidAmount.compareTo(minimumBid) < 0) {
            logger.warning("Bid validation failed: Bid below minimum increment");
            return BidStatus.REJECTED;
        }

        // Check if auction has expired
        if (LocalDateTime.now().isAfter(auction.getEndTime())) {
            logger.warning("Bid validation failed: Auction has expired");
            return BidStatus.REJECTED;
        }

        return BidStatus.ACCEPTED;
    }

    /**
     * Get bids for an auction
     */
    public List<Bid> getBidsForAuction(Long auctionId) {
        bidLock.readLock().lock();
        try {
            List<Bid> bids = auctionBids.get(auctionId);
            return bids != null ? new ArrayList<>(bids) : new ArrayList<>();
        } finally {
            bidLock.readLock().unlock();
        }
    }

    /**
     * Get current highest bid for auction
     */
    public Bid getCurrentHighestBid(Long auctionId) {
        List<Bid> bids = getBidsForAuction(auctionId);
        return bids.stream()
                .filter(bid -> bid.getStatus() == BidStatus.ACCEPTED)
                .max((b1, b2) -> b1.getBidAmount().compareTo(b2.getBidAmount()))
                .orElse(null);
    }

    /**
     * Auto-increment bid for a user
     */
    public BidStatus autoIncrementBid(Long auctionId, String bidderUsername, String sessionId) {
        Auction auction = auctionManager.getAuction(auctionId);
        if (auction == null) {
            return BidStatus.REJECTED;
        }

        BigDecimal newBidAmount = auction.getCurrentHighestBid()
                .add(auctionManager.getDefaultIncrementAmount());

        return submitBid(auctionId, bidderUsername, newBidAmount, sessionId);
    }

    /**
     * Send bid notification via JMS
     */
    private void sendBidNotification(Bid bid, Auction auction) {
        try {
            TextMessage message = jmsContext.createTextMessage();
            message.setText(createBidNotificationMessage(bid, auction));
            message.setLongProperty("auctionId", bid.getAuctionId());
            message.setStringProperty("bidder", bid.getBidderUsername());
            message.setStringProperty("amount", bid.getBidAmount().toString());
            message.setStringProperty("messageType", "BID_UPDATE");

            jmsContext.createProducer().send(bidQueue, message);

            logger.info("Bid notification sent for auction " + bid.getAuctionId());

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send bid notification", e);
        }
    }

    /**
     * Create notification message content
     */
    private String createBidNotificationMessage(Bid bid, Auction auction) {
        return String.format(
                "NEW_BID|%d|%s|%s|%s|%s",
                bid.getAuctionId(),
                auction.getItemName(),
                bid.getBidderUsername(),
                bid.getBidAmount().toString(),
                bid.getBidTime().toString()
        );
    }

    /**
     * Process auction closure and notify winners
     */
    public void processAuctionClosure(Long auctionId) {
        try {
            Auction auction = auctionManager.getAuction(auctionId);
            if (auction == null) {
                return;
            }

            Bid winningBid = getCurrentHighestBid(auctionId);
            if (winningBid != null) {
                // Send winner notification
                TextMessage message = jmsContext.createTextMessage();
                message.setText(String.format(
                        "AUCTION_WON|%d|%s|%s|%s",
                        auctionId,
                        auction.getItemName(),
                        winningBid.getBidderUsername(),
                        winningBid.getBidAmount().toString()
                ));
                message.setStringProperty("messageType", "AUCTION_WON");
                message.setLongProperty("auctionId", auctionId);

                jmsContext.createProducer().send(bidQueue, message);
                logger.info("Auction closure notification sent for auction " + auctionId);
            }

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send auction closure notification", e);
        }
    }
}
