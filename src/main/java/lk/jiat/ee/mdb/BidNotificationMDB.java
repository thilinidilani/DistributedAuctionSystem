package lk.jiat.ee.mdb;

import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.MessageDriven;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.jms.TextMessage;
import jakarta.ejb.EJB;

import lk.jiat.ee.ejb.AuctionManagerBean;
import lk.jiat.ee.model.Auction;

import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@MessageDriven(
        activationConfig = {
                @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue"),
                @ActivationConfigProperty(propertyName = "destination", propertyValue = "java:/jms/queue/BidQueue"),
                @ActivationConfigProperty(propertyName = "acknowledgeMode", propertyValue = "Auto-acknowledge"),
                @ActivationConfigProperty(propertyName = "maxSession", propertyValue = "10")
        }
)
public class BidNotificationMDB implements MessageListener {

    private static final Logger logger = Logger.getLogger(BidNotificationMDB.class.getName());

    @EJB
    private AuctionManagerBean auctionManager;

    // Static storage for connected clients (in real app, this would be managed differently)
    private static final Map<String, Set<String>> auctionSubscribers = new ConcurrentHashMap<>();
    private static final Map<String, String> userNotifications = new ConcurrentHashMap<>();

    @Override
    public void onMessage(Message message) {
        try {
            if (message instanceof TextMessage) {
                TextMessage textMessage = (TextMessage) message;
                String messageContent = textMessage.getText();
                String messageType = textMessage.getStringProperty("messageType");

                logger.info("Received message: " + messageType + " - " + messageContent);

                switch (messageType) {
                    case "BID_UPDATE":
                        processBidUpdate(textMessage, messageContent);
                        break;
                    case "AUCTION_WON":
                        processAuctionWon(textMessage, messageContent);
                        break;
                    case "AUCTION_CLOSED":
                        processAuctionClosed(textMessage, messageContent);
                        break;
                    default:
                        logger.warning("Unknown message type: " + messageType);
                }

            } else {
                logger.warning("Received non-text message: " + message.getClass().getName());
            }

        } catch (JMSException e) {
            logger.log(Level.SEVERE, "Error processing message", e);
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Unexpected error in message processing", e);
        }
    }

    /**
     * Process bid update notifications
     */
    private void processBidUpdate(TextMessage message, String content) throws JMSException {
        Long auctionId = message.getLongProperty("auctionId");
        String bidder = message.getStringProperty("bidder");
        String amount = message.getStringProperty("amount");

        // Parse message content: NEW_BID|auctionId|itemName|bidder|amount|timestamp
        String[] parts = content.split("\\|");
        if (parts.length >= 5) {
            String itemName = parts[2];
            String timestamp = parts[4];

            // Create notification for all interested users
            String notification = String.format(
                    "New bid on '%s': $%s by %s at %s",
                    itemName, amount, bidder, timestamp
            );

            // Broadcast to subscribers
            broadcastToSubscribers(auctionId, notification);

            // Update auction statistics
            updateAuctionStatistics(auctionId);

            logger.info("Processed bid update for auction " + auctionId);
        }
    }

    /**
     * Process auction won notifications
     */
    private void processAuctionWon(TextMessage message, String content) throws JMSException {
        Long auctionId = message.getLongProperty("auctionId");

        // Parse message content: AUCTION_WON|auctionId|itemName|winner|amount
        String[] parts = content.split("\\|");
        if (parts.length >= 4) {
            String itemName = parts[2];
            String winner = parts[3];
            String amount = parts[4];

            // Create winner notification
            String winnerNotification = String.format(
                    "Congratulations! You won the auction for '%s' with a bid of $%s",
                    itemName, amount
            );

            // Store notification for winner
            storeUserNotification(winner, winnerNotification);

            // Create general notification
            String generalNotification = String.format(
                    "Auction closed: '%s' won by %s for $%s",
                    itemName, winner, amount
            );

            // Broadcast to all subscribers
            broadcastToSubscribers(auctionId, generalNotification);

            logger.info("Processed auction won notification for auction " + auctionId);
        }
    }

    /**
     * Process auction closed notifications
     */
    private void processAuctionClosed(TextMessage message, String content) throws JMSException {
        Long auctionId = message.getLongProperty("auctionId");

        // Parse message content and create notification
        String notification = "Auction " + auctionId + " has been closed";

        // Broadcast to subscribers
        broadcastToSubscribers(auctionId, notification);

        // Clean up subscribers for this auction
        cleanupAuctionSubscribers(auctionId);

        logger.info("Processed auction closed notification for auction " + auctionId);
    }

    /**
     * Broadcast notification to all subscribers of an auction
     */
    private void broadcastToSubscribers(Long auctionId, String notification) {
        String auctionKey = "auction_" + auctionId;
        Set<String> subscribers = auctionSubscribers.get(auctionKey);

        if (subscribers != null && !subscribers.isEmpty()) {
            for (String subscriber : subscribers) {
                storeUserNotification(subscriber, notification);
            }
            logger.info("Broadcast notification to " + subscribers.size() +
                    " subscribers for auction " + auctionId);
        }
    }

    /**
     * Store notification for a specific user
     */
    private void storeUserNotification(String username, String notification) {
        // In a real application, this would be stored in a database or cache
        // For this demo, we'll store in memory with timestamp
        String key = username + "_" + System.currentTimeMillis();
        userNotifications.put(key, notification);

        // Keep only recent notifications (last 100 per user)
        cleanupUserNotifications(username);

        logger.info("Stored notification for user " + username + ": " + notification);
    }

    /**
     * Update auction statistics after bid processing
     */
    private void updateAuctionStatistics(Long auctionId) {
        try {
            Auction auction = auctionManager.getAuction(auctionId);
            if (auction != null) {
                // Update any auction-specific statistics
                logger.fine("Updated statistics for auction " + auctionId);
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Error updating auction statistics", e);
        }
    }

    /**
     * Subscribe a user to auction notifications
     */
    public static void subscribeToAuction(String username, Long auctionId) {
        String auctionKey = "auction_" + auctionId;
        auctionSubscribers.computeIfAbsent(auctionKey, k -> ConcurrentHashMap.newKeySet())
                .add(username);

        Logger.getLogger(BidNotificationMDB.class.getName())
                .info("User " + username + " subscribed to auction " + auctionId);
    }

    /**
     * Unsubscribe a user from auction notifications
     */
    public static void unsubscribeFromAuction(String username, Long auctionId) {
        String auctionKey = "auction_" + auctionId;
        Set<String> subscribers = auctionSubscribers.get(auctionKey);
        if (subscribers != null) {
            subscribers.remove(username);
            if (subscribers.isEmpty()) {
                auctionSubscribers.remove(auctionKey);
            }
        }

        Logger.getLogger(BidNotificationMDB.class.getName())
                .info("User " + username + " unsubscribed from auction " + auctionId);
    }

    /**
     * Get notifications for a user
     */
    public static Map<String, String> getUserNotifications(String username) {
        Map<String, String> userNotifs = new ConcurrentHashMap<>();

        for (Map.Entry<String, String> entry : userNotifications.entrySet()) {
            if (entry.getKey().startsWith(username + "_")) {
                userNotifs.put(entry.getKey(), entry.getValue());
            }
        }

        return userNotifs;
    }

    /**
     * Clean up old notifications for a user
     */
    private void cleanupUserNotifications(String username) {
        userNotifications.entrySet().removeIf(entry -> {
            String key = entry.getKey();
            if (key.startsWith(username + "_")) {
                try {
                    String timestamp = key.substring(key.lastIndexOf("_") + 1);
                    long time = Long.parseLong(timestamp);
                    // Remove notifications older than 1 hour
                    return System.currentTimeMillis() - time > 3600000;
                } catch (NumberFormatException e) {
                    return true; // Remove malformed entries
                }
            }
            return false;
        });
    }

    /**
     * Clean up subscribers when auction closes
     */
    private void cleanupAuctionSubscribers(Long auctionId) {
        String auctionKey = "auction_" + auctionId;
        auctionSubscribers.remove(auctionKey);
        logger.info("Cleaned up subscribers for closed auction " + auctionId);
    }

    /**
     * Get current subscription statistics
     */
    public static Map<String, Object> getSubscriptionStatistics() {
        Map<String, Object> stats = new ConcurrentHashMap<>();
        stats.put("totalAuctionsWithSubscribers", auctionSubscribers.size());
        stats.put("totalNotificationsStored", userNotifications.size());

        int totalSubscribers = auctionSubscribers.values().stream()
                .mapToInt(Set::size)
                .sum();
        stats.put("totalSubscribers", totalSubscribers);

        return stats;
    }
}
