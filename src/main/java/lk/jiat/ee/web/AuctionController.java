package lk.jiat.ee.web;

import jakarta.ejb.EJB;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Named;
import lk.jiat.ee.model.Auction;
import lk.jiat.ee.ejb.AuctionManagerBean;

import java.util.List;

@Named
@RequestScoped
public class AuctionController {

    @EJB
    private AuctionManagerBean auctionManager;

    public List<Auction> getAllAuctions() {
        return auctionManager.getAllActiveAuctions();
    }
}
