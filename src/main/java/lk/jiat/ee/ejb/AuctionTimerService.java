package lk.jiat.ee.ejb;

import lk.jiat.ee.model.Auction;
import lk.jiat.ee.model.Auction.AuctionStatus;

import jakarta.ejb.EJB;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.Timer;
import jakarta.ejb.TimerService;
import jakarta.annotation.Resource;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Queue;
import jakarta.jms.TextMessage;

import java.util.List;
import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

@Singleton
@Startup
public class AuctionTimerService {

    private static final Logger logger = Logger.getLogger(AuctionTimerService.class.getName());

    // Performance counters
    private final AtomicLong processedAuctions = new AtomicLong(0);
    private final AtomicLong maintenanceRuns = new AtomicLong(0);
    private final AtomicLong healthChecks = new AtomicLong(0);

    @EJB
    private AuctionManagerBean auctionManager;

    @EJB
    private BidManagerBean bidManager;

    @Resource
    private TimerService timerService;

    @Inject
    private JMSContext jmsContext;

    @Resource(lookup = "java:/jms/queue/BidQueue")
    private Queue bidQueue;

    @Schedule(hour = "*", minute = "*", second = "0", persistent = false)
    public void checkExpiredAuctions() {
        try {
            logger.fine("Checking for expired auctions...");

            List<Auction> expiredAuctions = auctionManager.checkAndCloseExpiredAuctions();

            if (!expiredAuctions.isEmpty()) {
                logger.info("Found " + expiredAuctions.size() + " expired auctions");

                for (Auction auction : expiredAuctions) {
                    processAuctionClosure(auction);
                    processedAuctions.incrementAndGet();
                }
            }

        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error checking expired auctions", e);
        }
    }

    @Schedule(hour = "*", minute = "*/5", second = "0", persistent = false)
    public void performSystemMaintenance() {
        try {
            logger.fine("Performing system maintenance...");
            maintenanceRuns.incrementAndGet();

            // Log system statistics
            var stats = auctionManager.getSystemStatistics();
            logger.info("System Stats: " + stats);

            // Performance metrics
            logger.info(String.format("Timer Service Metrics - Processed Auctions: %d, Maintenance Runs: %d, Health Checks: %d",
                    processedAuctions.get(), maintenanceRuns.get(), healthChecks.get()));

        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error during system maintenance", e);
        }
    }

    private void processAuctionClosure(Auction auction) {
        try {
            logger.info("Processing closure for auction: " + auction.getAuctionId());

            // Update auction status
            auctionManager.updateAuctionStatus(auction.getAuctionId(), AuctionStatus.CLOSED);

            // Process winning bid
            if (auction.getCurrentHighestBidder() != null) {
                bidManager.processAuctionClosure(auction.getAuctionId());

                // Send closure notification
                sendAuctionClosureNotification(auction);

                // Log successful closure
                logger.info("Auction " + auction.getAuctionId() +
                        " closed. Winner: " + auction.getCurrentHighestBidder() +
                        " with bid: $" + auction.getCurrentHighestBid());

                // Send winner notification
                sendWinnerNotification(auction);

            } else {
                logger.info("Auction " + auction.getAuctionId() +
                        " closed with no bids");

                // Send no-bid closure notification
                sendNoBidClosureNotification(auction);
            }

        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error processing auction closure for auction " +
                    auction.getAuctionId(), e);
        }
    }

    /**
     * Send auction closure notification via JMS
     */
    private void sendAuctionClosureNotification(Auction auction) {
        try {
            TextMessage message = jmsContext.createTextMessage();
            message.setText(String.format(
                    "AUCTION_CLOSED|%d|%s|%s|%s",
                    auction.getAuctionId(),
                    auction.getItemName(),
                    auction.getCurrentHighestBidder() != null ? auction.getCurrentHighestBidder() : "NONE",
                    auction.getCurrentHighestBid().toString()
            ));
            message.setStringProperty("messageType", "AUCTION_CLOSED");
            message.setLongProperty("auctionId", auction.getAuctionId());
            message.setLongProperty("timestamp", System.currentTimeMillis());

            jmsContext.createProducer().send(bidQueue, message);

            logger.info("Auction closure notification sent for auction " + auction.getAuctionId());

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send auction closure notification", e);
        }
    }

    /**
     * Send no-bid closure notification
     */
    private void sendNoBidClosureNotification(Auction auction) {
        try {
            TextMessage message = jmsContext.createTextMessage();
            message.setText(String.format(
                    "AUCTION_NO_BIDS|%d|%s",
                    auction.getAuctionId(),
                    auction.getItemName()
            ));
            message.setStringProperty("messageType", "AUCTION_NO_BIDS");
            message.setLongProperty("auctionId", auction.getAuctionId());
            message.setLongProperty("timestamp", System.currentTimeMillis());

            jmsContext.createProducer().send(bidQueue, message);

            logger.info("No-bid closure notification sent for auction " + auction.getAuctionId());

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send no-bid closure notification", e);
        }
    }

    /**
     * Send winner notification to successful bidder
     */
    private void sendWinnerNotification(Auction auction) {
        try {
            TextMessage message = jmsContext.createTextMessage();
            message.setText(String.format(
                    "AUCTION_WON|%d|%s|%s|%s",
                    auction.getAuctionId(),
                    auction.getItemName(),
                    auction.getCurrentHighestBidder(),
                    auction.getCurrentHighestBid().toString()
            ));
            message.setStringProperty("messageType", "AUCTION_WON");
            message.setStringProperty("winner", auction.getCurrentHighestBidder());
            message.setLongProperty("auctionId", auction.getAuctionId());
            message.setLongProperty("timestamp", System.currentTimeMillis());

            jmsContext.createProducer().send(bidQueue, message);

            logger.info("Winner notification sent for auction " + auction.getAuctionId());

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send winner notification", e);
        }
    }

    /**
     * Send health alert notification when system components fail
     */
    private void sendHealthAlertNotification() {
        try {
            TextMessage message = jmsContext.createTextMessage();
            message.setText("SYSTEM_HEALTH_ALERT|" + new Date().toString());
            message.setStringProperty("messageType", "SYSTEM_HEALTH_ALERT");
            message.setLongProperty("timestamp", System.currentTimeMillis());

            jmsContext.createProducer().send(bidQueue, message);

            logger.warning("Health alert notification sent");

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Failed to send health alert notification", e);
        }
    }



    /**
     * Check system resources
     */
    private boolean checkSystemResources() {
        try {
            // Check memory usage
            Runtime runtime = Runtime.getRuntime();
            long totalMemory = runtime.totalMemory();
            long freeMemory = runtime.freeMemory();
            long usedMemory = totalMemory - freeMemory;

            double memoryUsagePercent = (double) usedMemory / totalMemory * 100;

            if (memoryUsagePercent > 85.0) {
                logger.warning("High memory usage detected: " + memoryUsagePercent + "%");
                return false;
            }

            return true;

        } catch (Exception e) {
            logger.log(Level.WARNING, "Error checking system resources", e);
            return false;
        }
    }



    /**
     * Get timer service statistics
     */
    public String getTimerStatistics() {
        return String.format(
                "Timer Service Statistics - Processed Auctions: %d, Maintenance Runs: %d, Health Checks: %d",
                processedAuctions.get(), maintenanceRuns.get(), healthChecks.get()
        );
    }

    /**
     * Reset statistics counters
     */
    public void resetStatistics() {
        processedAuctions.set(0);
        maintenanceRuns.set(0);
        healthChecks.set(0);
        logger.info("Timer service statistics reset");
    }
}
