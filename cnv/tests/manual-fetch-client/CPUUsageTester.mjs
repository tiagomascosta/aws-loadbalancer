import fetch from 'node-fetch';
import fs from 'fs';
import path from 'path';

// Function to read image file and send POST request
async function sendPostRequest(imagePath) {
    try {
        const imageData = fs.readFileSync(imagePath);

        const response = await fetch(`http://${host}:${port}/${operation}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/octet-stream' },
            body: imageData
        });

        const responseData = await response.blob();
        console.log('Response received:', responseData);

        // Handle the response data as needed
    } catch (error) {
        console.error('Error sending POST request:', error);
    }
}

// Function to send requests sequentially
function sendRequestsSequentially(images, intervals, requestCounts) {
    let index = 0;
    let intervalIndex = 0;
    let requestCount = 0;

    function sendNextRequest() {
        if (intervalIndex >= intervals.length) {
            // Stop sending requests after completing all intervals
            return;
        }

        if (requestCount >= requestCounts[intervalIndex]) {
            // Move to the next interval after sending the specified number of requests
            requestCount = 0;
            intervalIndex++;
            index = 0; // Reset the index to loop through images again
        }

        if (intervalIndex >= intervals.length) {
            // Stop sending requests if all intervals are done
            return;
        }

        if (index >= images.length) {
            // Loop back to the beginning of the images array if all images are used
            index = 0;
        }

        sendPostRequest(images[index]);

        // Move to the next image
        index++;

        // Increment the count of requests sent for the current interval
        requestCount++;

        // Schedule the next request with the appropriate interval
        setTimeout(sendNextRequest, intervals[intervalIndex]);
    }

    // Start sending requests
    sendNextRequest();
}

const host = '127.0.0.1';
const port = '8000';
const operation = 'blurimage';
const imagePaths = [
    'images/airplane.jpg',
    'images/bird.jpg',
    'images/cat.jpg',
    'images/deer.jpg',
    'images/dog.jpg',
    'images/dull.jpg',
    'images/frog.jpg',
    'images/horse.jpg',
    'images/kodim17.jpg'
].map(image => path.resolve(image));

// Define the intervals between requests in milliseconds
const intervals = [
    1000, // 1 second
    500,  // 500 milliseconds
    250,  // 250 milliseconds
    100,  // 100 milliseconds
    50,   // 50 milliseconds
    10    // 10 milliseconds
];

// Define the number of requests for each interval
const requestCounts = [
    5,   // 5 requests at 1 second interval
    10,  // 10 requests at 500 milliseconds interval
    20,  // 20 requests at 250 milliseconds interval
    50,  // 50 requests at 100 milliseconds interval
    100, // 100 requests at 50 milliseconds interval
    500  // 500 requests at 10 milliseconds interval
];

sendRequestsSequentially(imagePaths, intervals, requestCounts);
