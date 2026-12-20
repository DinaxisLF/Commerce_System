package com.dinaxis.ttbackend.model;

public enum StockMovementReason {
    SALE,       // system: order created
    CANCEL,     // system: sub-order or order canceled
    RESTOCK,    // manual: stock in
    WASTE,      // manual: stock out
    ADJUSTMENT  // manual: count correction, either way
}
