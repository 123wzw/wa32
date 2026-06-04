#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
模拟事务参与者服务，用于压测
"""

from flask import Flask, request, jsonify
import time
import random
import threading

app = Flask(__name__)

request_count = 0
request_lock = threading.Lock()


@app.route('/api/try', methods=['POST'])
def try_endpoint():
    global request_count
    with request_lock:
        request_count += 1
    
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.01, 0.05)
    time.sleep(delay)
    
    if random.random() < 0.01:
        return jsonify({
            'success': False,
            'message': 'Simulated error',
            'txId': tx_id
        }), 500
    
    return jsonify({
        'success': True,
        'message': 'Try success',
        'txId': tx_id,
        'delay': delay
    })


@app.route('/api/confirm', methods=['POST'])
def confirm_endpoint():
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.005, 0.02)
    time.sleep(delay)
    
    return jsonify({
        'success': True,
        'message': 'Confirm success',
        'txId': tx_id
    })


@app.route('/api/cancel', methods=['POST'])
def cancel_endpoint():
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.005, 0.02)
    time.sleep(delay)
    
    return jsonify({
        'success': True,
        'message': 'Cancel success',
        'txId': tx_id
    })


@app.route('/api/commit', methods=['POST'])
def commit_endpoint():
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.01, 0.05)
    time.sleep(delay)
    
    return jsonify({
        'success': True,
        'message': 'Commit success',
        'txId': tx_id
    })


@app.route('/api/rollback', methods=['POST'])
def rollback_endpoint():
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.01, 0.03)
    time.sleep(delay)
    
    return jsonify({
        'success': True,
        'message': 'Rollback success',
        'txId': tx_id
    })


@app.route('/api/compensate', methods=['POST'])
def compensate_endpoint():
    tx_id = request.headers.get('X-TX-ID', '')
    delay = random.uniform(0.01, 0.03)
    time.sleep(delay)
    
    return jsonify({
        'success': True,
        'message': 'Compensate success',
        'txId': tx_id
    })


@app.route('/api/health', methods=['GET'])
def health():
    return jsonify({
        'status': 'UP',
        'requestCount': request_count
    })


if __name__ == '__main__':
    import sys
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8081
    app.run(host='0.0.0.0', port=port, threaded=True)
