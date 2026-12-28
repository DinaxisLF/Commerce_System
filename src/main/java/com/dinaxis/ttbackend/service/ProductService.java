package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.Product;
import com.dinaxis.ttbackend.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;

@Service
public class ProductService {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryService inventoryService;

    @Transactional
    public Product createProduct(Product newProduct){
        newProduct.setId(null); // a client-sent id would make save() overwrite that existing product
        if(newProduct.getStock() == null){
            newProduct.setStock(0);
        }
        Product stockProduct = null;
        if(newProduct.getStockProductId() != null){
            stockProduct = getProductById(newProduct.getStockProductId());
            if(stockProduct.getStockProductId() != null){
                throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, stockProduct.getName() + " already uses another product's stock");
            }
            if(newProduct.getStock() > 0){
                throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "A product that shares stock can't have its own initial stock");
            }
        }
        Product saved = productRepository.save(newProduct);
        inventoryService.recordInitialStock(saved);
        saved.setStockProduct(stockProduct); // after recording: from here getStock() is the shared stock
        return saved;
    }

    public Product getProductById(int id){
        return productRepository.findById(id)
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.NOT_FOUND, "Product not found with id: " + id));
    }

    public List<Product> getAllProducts(){
        return productRepository.findAll();
    }

    @Transactional
    public Product updateProduct(int id, Product product){
        Product existing = getProductById(id);
        existing.setName(product.getName());
        existing.setCategory(product.getCategory());
        existing.setPrice(product.getPrice());
        // Stock is ignored here: it only changes through stock adjustments, so every change is logged. The stock link can't change either.
        if (product.getActive() != null) {
            existing.setActive(product.getActive());
        }
        return productRepository.save(existing);
    }

    // Soft delete: sold products are referenced by sub_order_items, a hard delete would violate the FK.
    @Transactional
    public Product deleteProduct(int id){
        Product product = getProductById(id);
        product.setActive(false);
        return productRepository.save(product);
    }
}
